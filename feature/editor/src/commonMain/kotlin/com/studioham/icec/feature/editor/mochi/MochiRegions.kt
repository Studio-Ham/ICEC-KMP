package com.studioham.icec.feature.editor.mochi

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// The separate regions of the paint: docs/specs/mochi-elastic.md 4.2절 영역.

/** A blurred byte of 13 or more is in a region: the 0.05 of the grab predicate. */
private const val REGION_BYTE = 13

/** The mask pixels a region box grows by on each side, so its blurred edge stays inside. */
private const val BOX_PAD = 3

/**
 * The 8-connected parts of the blurred [mask] at 0.05 or more (spec 4.2절 영역): paint apart is two regions, paint that
 * touches is one. [sync] labels them again after a mask change; ids run from 0 until [count] and change on a relabel.
 * Not thread-safe: drive it from one thread.
 */
internal class MochiRegions(
    private val mask: MochiMaskBuffer,
) {
    private val width = mask.width
    private val height = mask.height

    /** The region id per mask pixel, row-major, or -1. */
    private val labels = IntArray(width * height) { -1 }
    private val stack = IntArray(width * height)

    var count = 0
        private set

    /** Per region: left, top, right, bottom in mask pixels, right and bottom exclusive, [BOX_PAD] added. */
    private var boxes = IntArray(0)

    /** The [MochiMaskBuffer.version] the labels hold. */
    var labeledVersion = -1
        private set

    /** Labels the regions again when the mask changed since the last call; returns true then. */
    fun sync(): Boolean {
        if (mask.version == labeledVersion) return false
        labeledVersion = mask.version
        labels.fill(-1)
        count = 0
        val blurred = mask.blurred
        for (seed in labels.indices) {
            if (labels[seed] >= 0 || blurred.u8(seed) < REGION_BYTE) continue
            var left = width
            var top = height
            var right = -1
            var bottom = -1
            var size = 0
            labels[seed] = count
            stack[size++] = seed
            while (size > 0) {
                val k = stack[--size]
                val x = k % width
                val y = k / width
                left = min(left, x)
                right = max(right, x)
                top = min(top, y)
                bottom = max(bottom, y)
                for (ny in max(0, y - 1)..min(height - 1, y + 1)) {
                    for (nx in max(0, x - 1)..min(width - 1, x + 1)) {
                        val n = ny * width + nx
                        if (labels[n] < 0 && blurred.u8(n) >= REGION_BYTE) {
                            labels[n] = count
                            stack[size++] = n
                        }
                    }
                }
            }
            if (boxes.size < 4 * (count + 1)) boxes = boxes.copyOf(max(16, boxes.size * 2))
            boxes[4 * count] = max(0, left - BOX_PAD)
            boxes[4 * count + 1] = max(0, top - BOX_PAD)
            boxes[4 * count + 2] = min(width, right + 1 + BOX_PAD)
            boxes[4 * count + 3] = min(height, bottom + 1 + BOX_PAD)
            count++
        }
        return true
    }

    /**
     * The region of original point (u, v), or -1. A point that passes [MochiMaskBuffer.grabbable] has a bilinear
     * neighbour at 13 or more, and those neighbours touch, so they share one region.
     */
    fun at(
        u: Float,
        v: Float,
    ): Int {
        if (!(u in 0f..1f && v in 0f..1f)) return -1
        val x0 = (u.toDouble() * width - 0.5).coerceIn(0.0, width - 1.0).toInt()
        val y0 = (v.toDouble() * height - 0.5).coerceIn(0.0, height - 1.0).toInt()
        for (y in y0..min(y0 + 1, height - 1)) {
            for (x in x0..min(x0 + 1, width - 1)) {
                if (labels[y * width + x] >= 0) return labels[y * width + x]
            }
        }
        return -1
    }

    /**
     * The bilinear 0..1 blurred mask of region [id] at mask point (x, y), pixel centers at +0.5: 0 outside the photo,
     * so a region on the photo edge keeps its rear there, and 0 over other regions.
     */
    fun alpha(
        id: Int,
        x: Float,
        y: Float,
    ): Float {
        if (!(x >= 0f && y >= 0f && x <= width && y <= height)) return 0f
        val sx = (x - 0.5f).coerceIn(0f, width - 1f)
        val sy = (y - 0.5f).coerceIn(0f, height - 1f)
        val x0 = sx.toInt()
        val y0 = sy.toInt()
        val x1 = min(x0 + 1, width - 1)
        val y1 = min(y0 + 1, height - 1)
        val fx = sx - x0
        val fy = sy - y0
        val top = byte(id, y0 * width + x0) * (1f - fx) + byte(id, y0 * width + x1) * fx
        val bottom = byte(id, y1 * width + x0) * (1f - fx) + byte(id, y1 * width + x1) * fx
        return (top * (1f - fy) + bottom * fy) / 255f
    }

    /** The diagonal of the box of region [id], mask pixels. */
    fun diagonal(id: Int) = hypot((boxes[4 * id + 2] - boxes[4 * id]).toFloat(), (boxes[4 * id + 3] - boxes[4 * id + 1]).toFloat())

    /** Writes the blurred mask of region [id] over [out], 0 elsewhere: the mask-size alpha its layer draws. */
    fun bytes(
        id: Int,
        out: ByteArray,
    ) {
        for (i in out.indices) out[i] = if (labels[i] == id) mask.blurred[i] else 0
    }

    private fun byte(
        id: Int,
        i: Int,
    ) = if (labels[i] == id) mask.blurred.u8(i) else 0
}

private fun ByteArray.u8(i: Int) = this[i].toInt() and 0xFF

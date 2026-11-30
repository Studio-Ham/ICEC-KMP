package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.unit.IntSize
import com.studioham.icec.face.FaceBounds
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The custom mask: docs/specs/mochi-deformation.md 4절.

/** The long side of the mask and the alpha map. */
internal const val MAP_MAX_SIDE = 512

/** Alpha or mask weight under this neither grabs nor moves a pin (spec 2절, 3절). */
internal const val MIN_WEIGHT = 0.05f

private const val STAMP_CORE = 0.60f
private const val FACE_CORE = 0.70f

/** Map pixels for a [width] x [height] photo: the aspect kept, the long side at most [MAP_MAX_SIDE]. */
internal fun mapSize(
    width: Int,
    height: Int,
): IntSize {
    val scale = min(1f, MAP_MAX_SIDE.toFloat() / max(width, height))
    return IntSize(max(1, (width * scale).roundToInt()), max(1, (height * scale).roundToInt()))
}

/** The bilinear 0..1 value of an 8-bit `width x height` map at photo point (u, v), clamped at the edges. */
internal fun ByteArray.sample(
    width: Int,
    height: Int,
    u: Float,
    v: Float,
): Float {
    val x = (u * width - 0.5f).coerceIn(0f, width - 1f)
    val y = (v * height - 0.5f).coerceIn(0f, height - 1f)
    val x0 = x.toInt()
    val y0 = y.toInt()
    val x1 = min(x0 + 1, width - 1)
    val y1 = min(y0 + 1, height - 1)
    val fx = x - x0
    val fy = y - y0
    val top = u8(y0 * width + x0) * (1f - fx) + u8(y0 * width + x1) * fx
    val bottom = u8(y1 * width + x0) * (1f - fx) + u8(y1 * width + x1) * fx
    return (top * (1f - fy) + bottom * fy) / 255f
}

private fun ByteArray.u8(i: Int) = this[i].toInt() and 0xFF

/** 1 inside [core] of the normalized radius [r], then a smoothstep down to 0 at 1. */
private fun softness(
    r: Float,
    core: Float,
): Float {
    if (r <= core) return 1f
    val s = (r - core) / (1f - core)
    return 1f - s * s * (3f - 2f * s)
}

/**
 * The 8-bit custom mask of a [imageWidth] x [imageHeight] photo (spec 4절) and its blurred weight at every [mesh]
 * vertex. All buffers are allocated once. Not thread-safe: drive it from one thread.
 *
 * Each change marks a dirty rect. [flush] blurs it and re-samples [vertexWeights] there; then draw [pixels] in the
 * `changed*` rect with `MaskOverlaySurface.update` and call [MochiMeshDeformer.update].
 */
internal class MochiMaskBuffer(
    imageWidth: Int,
    imageHeight: Int,
    private val mesh: MeshSpec,
) {
    val width: Int
    val height: Int

    init {
        val size = mapSize(imageWidth, imageHeight)
        width = size.width
        height = size.height
    }

    /** The painted mask, row-major unsigned bytes. */
    val pixels = ByteArray(width * height)

    /** Non-zero [pixels], kept on every write, so [hasCustomMask] is O(1) (AC-07). */
    var nonZeroPixels = 0
        private set

    /** False: the whole photo deforms. True: only the painted area does. */
    val hasCustomMask: Boolean get() = nonZeroPixels > 0

    /** The blurred mask at each mesh vertex, 0..1, row-major. */
    val vertexWeights = FloatArray(mesh.vertexCount)

    private val blurred = ByteArray(width * height)
    private val rowSums = IntArray(width * height)
    private val strokeBackup = ByteArray(width * height)
    private var backupNonZero = 0
    private val blurRadius = max(2, (max(width, height) * 0.008f).roundToInt())

    // Changes since the last flush: [left, right) x [top, bottom), empty when right <= left.
    private var dirtyLeft = Int.MAX_VALUE
    private var dirtyTop = Int.MAX_VALUE
    private var dirtyRight = Int.MIN_VALUE
    private var dirtyBottom = Int.MIN_VALUE

    /** The rect the last [flush] rewrote: [changedLeft, changedRight) x [changedTop, changedBottom). */
    var changedLeft = 0
        private set
    var changedTop = 0
        private set
    var changedRight = 0
        private set
    var changedBottom = 0
        private set

    private var stroking = false
    private var strokeChanged = false
    private var tool = MaskBrushTool.Brush
    private var stampRadius = 0f
    private var lastX = 0f
    private var lastY = 0f

    /** A copy of the blurred mask, the [weightAt] source, for the save. */
    fun copyWeights(): ByteArray = blurred.copyOf()

    /** The blurred mask at photo point (u, v), 0..1. */
    fun weightAt(
        u: Float,
        v: Float,
    ) = blurred.sample(width, height, u, v)

    /** Starts a stroke at (u, v) with a radius of [radiusRatio] of the short side, and keeps a copy for [cancelStroke]. */
    fun beginStroke(
        u: Float,
        v: Float,
        radiusRatio: Float,
        tool: MaskBrushTool,
    ) {
        pixels.copyInto(strokeBackup)
        backupNonZero = nonZeroPixels
        stroking = true
        strokeChanged = false
        this.tool = tool
        stampRadius = radiusRatio * min(width, height)
        lastX = u * width
        lastY = v * height
        stamp(lastX, lastY)
    }

    /** Stamps toward (u, v) at most a third of the radius apart; the rest carries over to the next move. */
    fun strokeTo(
        u: Float,
        v: Float,
    ) {
        if (!stroking) return
        val spacing = max(1f, stampRadius / 3f)
        val x = u * width
        val y = v * height
        var distance = hypot(x - lastX, y - lastY)
        if (distance < spacing) return
        val stepX = (x - lastX) / distance * spacing
        val stepY = (y - lastY) / distance * spacing
        while (distance >= spacing) {
            lastX += stepX
            lastY += stepY
            stamp(lastX, lastY)
            distance -= spacing
        }
    }

    /** Ends the stroke. Returns whether it changed the mask (an Undo step). */
    fun endStroke(): Boolean {
        stroking = false
        return strokeChanged
    }

    /** Puts back the mask from before the stroke (second finger, background; AC-06). */
    fun cancelStroke() {
        if (!stroking) return
        stroking = false
        strokeBackup.copyInto(pixels)
        nonZeroPixels = backupNonZero
        markAll()
    }

    /**
     * Adds a soft ellipse inscribed in each face box (AC-08): 255 inside 70% of the radii, feathered over the rest.
     * Painted pixels stay; the larger value wins. Returns whether the mask changed.
     */
    fun fillFaces(faces: List<FaceBounds>): Boolean {
        var changed = false
        for (face in faces) {
            val cx = (face.left + face.right) * 0.5f * width
            val cy = (face.top + face.bottom) * 0.5f * height
            val rx = (face.right - face.left) * 0.5f * width
            val ry = (face.bottom - face.top) * 0.5f * height
            if (rx <= 0f || ry <= 0f) continue
            val left = max(0, floor(cx - rx).toInt())
            val top = max(0, floor(cy - ry).toInt())
            val right = min(width, ceil(cx + rx).toInt())
            val bottom = min(height, ceil(cy + ry).toInt())
            for (y in top until bottom) {
                for (x in left until right) {
                    val r = hypot((x + 0.5f - cx) / rx, (y + 0.5f - cy) / ry)
                    if (r >= 1f) continue
                    if (write(y * width + x, (255 * softness(r, FACE_CORE)).roundToInt(), onlyRaise = true)) changed = true
                }
            }
            markDirty(left, top, right, bottom)
        }
        return changed
    }

    /** Empties the mask: the whole photo deforms again. */
    fun clear() {
        stroking = false
        pixels.fill(0)
        nonZeroPixels = 0
        markAll()
    }

    /** A copy of [pixels] for Undo. */
    fun copyPixels(): ByteArray = pixels.copyOf()

    /** Replaces the mask with a [copyPixels] result (Undo, Redo). */
    fun restore(mask: ByteArray) {
        stroking = false
        mask.copyInto(pixels)
        nonZeroPixels = pixels.count { it != 0.toByte() }
        markAll()
    }

    /**
     * Blurs the changes since the last flush with a separable box blur and re-samples [vertexWeights] there. Returns
     * false when nothing changed; else the `changed*` rect holds the rewritten area.
     */
    fun flush(): Boolean {
        if (dirtyRight <= dirtyLeft) return false
        changedLeft = max(0, dirtyLeft - blurRadius)
        changedTop = max(0, dirtyTop - blurRadius)
        changedRight = min(width, dirtyRight + blurRadius)
        changedBottom = min(height, dirtyBottom + blurRadius)
        dirtyLeft = Int.MAX_VALUE
        dirtyTop = Int.MAX_VALUE
        dirtyRight = Int.MIN_VALUE
        dirtyBottom = Int.MIN_VALUE
        blur()
        refreshVertexWeights()
        return true
    }

    private fun stamp(
        cx: Float,
        cy: Float,
    ) {
        val radius = stampRadius
        val left = max(0, floor(cx - radius).toInt())
        val top = max(0, floor(cy - radius).toInt())
        val right = min(width, ceil(cx + radius).toInt())
        val bottom = min(height, ceil(cy + radius).toInt())
        for (y in top until bottom) {
            for (x in left until right) {
                val r = hypot(x + 0.5f - cx, y + 0.5f - cy)
                if (r >= radius) continue
                val a = softness(r / radius, STAMP_CORE)
                val i = y * width + x
                val old = pixels.u8(i)
                val value =
                    if (tool == MaskBrushTool.Brush) {
                        old + ((255 - old) * a).roundToInt()
                    } else {
                        erased(old, a)
                    }
                if (write(i, value, onlyRaise = false)) strokeChanged = true
            }
        }
        markDirty(left, top, right, bottom)
    }

    /** `old * (1 - a)`; under 0.5 it is 0, and a stamp of 5% or more takes at least 1 so the edge never stalls (AC-07). */
    private fun erased(
        old: Int,
        a: Float,
    ): Int {
        val next = old * (1f - a)
        val value = if (next < 0.5f) 0 else next.roundToInt()
        return if (a >= 0.05f && old > 0) min(value, old - 1) else value
    }

    private fun write(
        i: Int,
        value: Int,
        onlyRaise: Boolean,
    ): Boolean {
        val old = pixels.u8(i)
        if (value == old || (onlyRaise && value < old)) return false
        pixels[i] = value.toByte()
        if (old == 0) {
            nonZeroPixels++
        } else if (value == 0) {
            nonZeroPixels--
        }
        return true
    }

    private fun markDirty(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        if (right <= left || bottom <= top) return
        dirtyLeft = min(dirtyLeft, left)
        dirtyTop = min(dirtyTop, top)
        dirtyRight = max(dirtyRight, right)
        dirtyBottom = max(dirtyBottom, bottom)
    }

    private fun markAll() = markDirty(0, 0, width, height)

    /** A box blur of radius [blurRadius] with clamped edges, over the `changed*` rect only. */
    private fun blur() {
        val r = blurRadius
        for (y in max(0, changedTop - r) until min(height, changedBottom + r)) {
            for (x in changedLeft until changedRight) {
                var sum = 0
                for (d in -r..r) sum += pixels.u8(y * width + (x + d).coerceIn(0, width - 1))
                rowSums[y * width + x] = sum
            }
        }
        val area = (2 * r + 1) * (2 * r + 1)
        for (y in changedTop until changedBottom) {
            for (x in changedLeft until changedRight) {
                var sum = 0
                for (d in -r..r) sum += rowSums[(y + d).coerceIn(0, height - 1) * width + x]
                blurred[y * width + x] = ((sum + area / 2) / area).toByte()
            }
        }
    }

    /** Re-samples the vertices whose bilinear neighbours fall in the `changed*` rect. */
    private fun refreshVertexWeights() {
        val cols = mesh.cols
        val rows = mesh.rows
        val c0 = floor((changedLeft - 1f) * cols / width).toInt().coerceIn(0, cols)
        val c1 = ceil((changedRight + 1f) * cols / width).toInt().coerceIn(0, cols)
        val r0 = floor((changedTop - 1f) * rows / height).toInt().coerceIn(0, rows)
        val r1 = ceil((changedBottom + 1f) * rows / height).toInt().coerceIn(0, rows)
        for (r in r0..r1) {
            for (c in c0..c1) {
                vertexWeights[r * (cols + 1) + c] = weightAt(c.toFloat() / cols, r.toFloat() / rows)
            }
        }
    }
}

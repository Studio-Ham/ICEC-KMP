package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.studioham.icec.face.FaceBounds
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.nextDown
import kotlin.math.nextUp
import kotlin.math.roundToInt

// The painted mask and the grab search: docs/specs/mochi-elastic.md 4.2절.

/** The long side of the mask. */
internal const val MAP_MAX_SIDE = 512

/** A bilinear blurred mask of 0.05 or more grabs: 12.75 in byte units, exact in Double. */
private const val MIN_MASK_BYTES = 12.75

private const val STAMP_CORE = 0.60f
private const val FACE_CORE = 0.70f

/** Mask pixels for a [width] x [height] photo: the aspect kept, the long side at most [MAP_MAX_SIDE]. */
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
 * The 8-bit mask of a [imageWidth] x [imageHeight] preview (spec 4.2절), its blurred weight at every [mesh] vertex,
 * and one grabbable original point per mask cell. [alpha] holds the preview alpha bits; null: every pixel is opaque.
 * All buffers are allocated once. Not thread-safe: drive it from one thread.
 *
 * Each change marks a dirty rect. [flush] blurs it, re-searches the cells over the samples the blur changed, and
 * re-samples [vertexWeights]; then draw [pixels] in the `changed*` rect with `MaskOverlaySurface.update` and call
 * [MochiMeshDeformer.update].
 */
internal class MochiMaskBuffer(
    private val imageWidth: Int,
    private val imageHeight: Int,
    private val mesh: MeshSpec,
    private val alpha: MochiAlphaMap? = null,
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

    /** Non-zero [pixels], kept on every write, so [hasRawMask] is O(1). */
    var nonZeroPixels = 0
        private set

    val hasRawMask: Boolean get() = nonZeroPixels > 0

    /** The blurred mask at each mesh vertex, 0..1, row-major. */
    val vertexWeights = FloatArray(mesh.vertexCount)

    /** The blurred mask, row-major unsigned bytes. Tests write it directly, then call [searchAll]. */
    internal val blurred = ByteArray(width * height)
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

    // The cells: column i in 0..width spans [cellStartU[i], cellStartU[i + 1]) between the sample centers, row j alike.
    // Within a cell the mask is bilinear; within its part over one preview pixel the alpha is constant (spec 4.2절).
    private val cellStartU = FloatArray(width + 2) { i -> firstFloat(i, (i - 0.5) / width) { cellIndex(it, width) } }
    private val cellStartV = FloatArray(height + 2) { j -> firstFloat(j, (j - 0.5) / height) { cellIndex(it, height) } }
    private val pixelStartU = FloatArray(imageWidth + 1) { p -> firstFloat(p, p.toDouble() / imageWidth) { pixelIndex(it, imageWidth) } }
    private val pixelStartV = FloatArray(imageHeight + 1) { p -> firstFloat(p, p.toDouble() / imageHeight) { pixelIndex(it, imageHeight) } }

    /** `(u, v)` per cell, row-major over `(width + 1) x (height + 1)` cells; NaN where the cell has no grabbable point. */
    internal val cellPoints = FloatArray((width + 1) * (height + 1) * 2) { Float.NaN }
    private var grabbableCells = 0

    /** Some original point passes [grabbable]. */
    val hasGrabbableMask: Boolean get() = grabbableCells > 0

    // The samples the last blur changed: [blurLeft, blurRight] x [blurTop, blurBottom], empty when left > right.
    private var blurLeft = 0
    private var blurTop = 0
    private var blurRight = -1
    private var blurBottom = -1

    private var stroking = false
    private var strokeChanged = false
    private var tool = MaskBrushTool.Brush
    private var stampRadius = 0f
    private var lastX = 0f
    private var lastY = 0f

    /** The blurred mask at photo point (u, v), 0..1. */
    fun weightAt(
        u: Float,
        v: Float,
    ) = blurred.sample(width, height, u, v)

    /**
     * The grab predicate (spec 4.2절 공통 좌표 판정): finite (u, v) in [0, 1], the real preview pixel there at alpha
     * >= 13, and the bilinear blurred mask >= 0.05, computed in Double.
     */
    fun grabbable(
        u: Float,
        v: Float,
    ): Boolean {
        if (!(u in 0f..1f && v in 0f..1f)) return false
        if (alpha != null && !alpha.isOpaque(pixelIndex(u, imageWidth), pixelIndex(v, imageHeight))) return false
        val x = (u.toDouble() * width - 0.5).coerceIn(0.0, width - 1.0)
        val y = (v.toDouble() * height - 0.5).coerceIn(0.0, height - 1.0)
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = min(x0 + 1, width - 1)
        val y1 = min(y0 + 1, height - 1)
        val fx = x - x0
        val fy = y - y0
        val top = blurred.u8(y0 * width + x0) * (1 - fx) + blurred.u8(y0 * width + x1) * fx
        val bottom = blurred.u8(y1 * width + x0) * (1 - fx) + blurred.u8(y1 * width + x1) * fx
        return top * (1 - fy) + bottom * fy >= MIN_MASK_BYTES
    }

    /**
     * The kept cell point nearest (0.5, 0.5), distances scaled by [scaleX], [scaleY] to short-side units; ties go in
     * row, then column order. Null when no cell has one.
     */
    fun nearestGrabbable(
        scaleX: Float,
        scaleY: Float,
    ): Offset? {
        if (grabbableCells == 0) return null
        var best: Offset? = null
        var bestDistance = Float.MAX_VALUE
        for (k in 0 until cellPoints.size / 2) {
            val u = cellPoints[2 * k]
            if (u.isNaN()) continue
            val v = cellPoints[2 * k + 1]
            val du = (u - 0.5f) * scaleX
            val dv = (v - 0.5f) * scaleY
            val distance = du * du + dv * dv
            if (distance < bestDistance) {
                bestDistance = distance
                best = Offset(u, v)
            }
        }
        return best
    }

    /** Searches every cell again; tests call it after writing [blurred]. Masks edits search only what they change. */
    internal fun searchAll() = search(0, 0, width, height)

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

    /** Puts back the mask from before the stroke (second finger, background; AC-08, AC-13). */
    fun cancelStroke() {
        if (!stroking) return
        stroking = false
        strokeBackup.copyInto(pixels)
        nonZeroPixels = backupNonZero
        markAll()
    }

    /**
     * Adds a soft ellipse inscribed in each face box (AC-10): 255 inside 70% of the radii, feathered over the rest.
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

    /** Empties the mask. */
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
     * Blurs the changes since the last flush with a separable box blur, re-searches the cells over the samples it
     * changed, and re-samples [vertexWeights] there. Returns false when nothing changed; else the `changed*` rect holds
     * the rewritten area.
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
        // The cells i and i + 1 read sample i.
        if (blurLeft <= blurRight) search(blurLeft, blurTop, blurRight + 1, blurBottom + 1)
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

    /** `old * (1 - a)`; under 0.5 it is 0, and a stamp of 5% or more takes at least 1 so the edge never stalls (AC-03). */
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
        blurLeft = Int.MAX_VALUE
        blurTop = Int.MAX_VALUE
        blurRight = -1
        blurBottom = -1
        for (y in changedTop until changedBottom) {
            for (x in changedLeft until changedRight) {
                var sum = 0
                for (d in -r..r) sum += rowSums[(y + d).coerceIn(0, height - 1) * width + x]
                val value = ((sum + area / 2) / area).toByte()
                if (blurred[y * width + x] == value) continue
                blurred[y * width + x] = value
                blurLeft = min(blurLeft, x)
                blurTop = min(blurTop, y)
                blurRight = max(blurRight, x)
                blurBottom = max(blurBottom, y)
            }
        }
    }

    /** Re-searches the cells [i0, i1] x [j0, j1], each for one grabbable point (spec 4.2절 잡기 가능 좌표 검색). */
    private fun search(
        i0: Int,
        j0: Int,
        i1: Int,
        j1: Int,
    ) {
        for (j in j0..min(j1, height)) {
            for (i in i0..min(i1, width)) {
                val k = 2 * (j * (width + 1) + i)
                val had = !cellPoints[k].isNaN()
                cellPoints[k] = Float.NaN
                cellPoints[k + 1] = Float.NaN
                searchCell(i, j, k)
                val has = !cellPoints[k].isNaN()
                if (has != had) grabbableCells += if (has) 1 else -1
            }
        }
    }

    /**
     * Keeps in [cellPoints] at [k] the first point of cell (i, j) that passes [grabbable], or none. A bilinear mask
     * peaks at a corner of each constant-alpha part, so the corners of the opaque parts are enough.
     */
    private fun searchCell(
        i: Int,
        j: Int,
        k: Int,
    ) {
        val x0 = (i - 1).coerceIn(0, width - 1)
        val x1 = i.coerceIn(0, width - 1)
        val y0 = (j - 1).coerceIn(0, height - 1)
        val y1 = j.coerceIn(0, height - 1)
        // Bytes all at 12 or less never reach 12.75.
        val top =
            max(
                max(blurred.u8(y0 * width + x0), blurred.u8(y0 * width + x1)),
                max(
                    blurred.u8(y1 * width + x0),
                    blurred.u8(y1 * width + x1),
                ),
            )
        if (top < MIN_ALPHA) return
        val uLo = cellStartU[i]
        val uHi = cellStartU[i + 1].nextDown()
        val vLo = cellStartV[j]
        val vHi = cellStartV[j + 1].nextDown()
        if (uLo > uHi || vLo > vHi) return
        for (py in pixelIndex(vLo, imageHeight)..pixelIndex(vHi, imageHeight)) {
            val va = max(vLo, pixelStartV[py])
            val vb = min(vHi, pixelStartV[py + 1].nextDown())
            if (va > vb) continue
            for (px in pixelIndex(uLo, imageWidth)..pixelIndex(uHi, imageWidth)) {
                if (alpha != null && !alpha.isOpaque(px, py)) continue
                val ua = max(uLo, pixelStartU[px])
                val ub = min(uHi, pixelStartU[px + 1].nextDown())
                if (ua > ub) continue
                when {
                    grabbable(ua, va) -> keep(k, ua, va)
                    grabbable(ub, va) -> keep(k, ub, va)
                    grabbable(ua, vb) -> keep(k, ua, vb)
                    grabbable(ub, vb) -> keep(k, ub, vb)
                    else -> continue
                }
                return
            }
        }
    }

    private fun keep(
        k: Int,
        u: Float,
        v: Float,
    ) {
        cellPoints[k] = u
        cellPoints[k + 1] = v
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

/** The preview pixel of coordinate [f] on an axis of [size] pixels; 1 is in the last pixel. Exact: `f * size` fits a Double. */
private fun pixelIndex(
    f: Float,
    size: Int,
) = min(floor(f.toDouble() * size).toInt(), size - 1)

/** The mask cell of coordinate [f] on an axis of [size] samples: 0 before the first center, [size] after the last. */
private fun cellIndex(
    f: Float,
    size: Int,
) = (floor(f.toDouble() * size - 0.5).toInt() + 1).coerceIn(0, size)

/** The least Float in [0, 1] whose [index] is [target] or more, from a [guess] within an ulp; past 1, `1f.nextUp()`. */
private inline fun firstFloat(
    target: Int,
    guess: Double,
    index: (Float) -> Int,
): Float {
    if (target <= 0) return 0f
    if (index(1f) < target) return 1f.nextUp()
    var f = guess.toFloat().coerceIn(0f, 1f)
    while (index(f) < target) f = f.nextUp()
    while (f > 0f && index(f.nextDown()) >= target) f = f.nextDown()
    return f
}

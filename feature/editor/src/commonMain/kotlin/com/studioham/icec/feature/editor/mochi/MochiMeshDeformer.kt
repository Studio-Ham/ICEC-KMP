package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The front layer meshes: docs/specs/mochi-elastic.md 4.4절.

private const val SHORT_SIDE_CELLS = 40
private const val LONG_SIDE_MAX_CELLS = 60

/** The region alpha (mask pixels × alpha) behind a point that still holds it still, so the soft rear tail stays. */
private const val DEAD = 1.5f

/** The cell of a mesh laid along the move, mask pixels, and its cell count limits per side. */
private const val CELL_PX = 4f
private const val MIN_CELLS = 8
private const val MAX_CELLS = 64

/** The photo grid: the least triangle area against the original, and the tries of its shear guard. */
private const val MIN_AREA_RATIO = 0.15f
private const val MAX_SHEAR_TRIES = 8

/** The photo grid changes its axis only when the other component is this much larger, so a diagonal pull does not flicker. */
private const val AXIS_HYSTERESIS = 1.25f

/** 40 cells on the short side, at most 60 on the long side: the photo grid of Android API 24–28 (spec 4.4절). */
internal fun mochiMeshSpec(
    width: Int,
    height: Int,
): MeshSpec =
    if (width <= height) {
        MeshSpec(SHORT_SIDE_CELLS, min(LONG_SIDE_MAX_CELLS, (SHORT_SIDE_CELLS * height.toFloat() / width).roundToInt()))
    } else {
        MeshSpec(min(LONG_SIDE_MAX_CELLS, (SHORT_SIDE_CELLS * width.toFloat() / height).roundToInt()), SHORT_SIDE_CELLS)
    }

private fun cross(
    ax: Float,
    ay: Float,
    bx: Float,
    by: Float,
    cx: Float,
    cy: Float,
) = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)

/**
 * One front layer mesh, row-major: [base] holds the original uv of each vertex (the texture point), [shown] the drawn
 * uv. The triangles are those of [mochiMeshIndices].
 */
internal class RegionMesh(
    capacity: Int,
) {
    var spec = MeshSpec(1, 1)
        internal set
    val base = FloatArray(capacity * 2)
    val shown = FloatArray(capacity * 2)
    internal val integral = FloatArray(capacity)

    /** The photo grid integrates along x, else along y. */
    internal var horizontal = true

    /** The original uv under shown uv (u, v): barycentric in the shown triangle that holds it; null off the mesh. */
    fun toOriginal(
        u: Float,
        v: Float,
    ): Offset? {
        val stride = spec.cols + 1
        for (r in 0 until spec.rows) {
            for (c in 0 until spec.cols) {
                val k00 = r * stride + c
                val k01 = k00 + stride
                (inTriangle(k00, k01, k01 + 1, u, v) ?: inTriangle(k00, k01 + 1, k00 + 1, u, v))?.let { return it }
            }
        }
        return null
    }

    private fun inTriangle(
        k0: Int,
        k1: Int,
        k2: Int,
        u: Float,
        v: Float,
    ): Offset? {
        val x0 = shown[2 * k0]
        val y0 = shown[2 * k0 + 1]
        val x1 = shown[2 * k1]
        val y1 = shown[2 * k1 + 1]
        val x2 = shown[2 * k2]
        val y2 = shown[2 * k2 + 1]
        val area = cross(x0, y0, x1, y1, x2, y2)
        if (area == 0f) return null
        val l0 = cross(u, v, x1, y1, x2, y2) / area
        val l1 = cross(x0, y0, u, v, x2, y2) / area
        val l2 = 1f - l0 - l1
        if (min(l0, min(l1, l2)) < -1e-4f) return null
        return Offset(
            l0 * base[2 * k0] + l1 * base[2 * k1] + l2 * base[2 * k2],
            l0 * base[2 * k0 + 1] + l1 * base[2 * k1 + 1] + l2 * base[2 * k2 + 1],
        )
    }
}

/**
 * The front layer of each moving region (spec 4.4절): its texture stretches along the spring, the rear held, the
 * grabbed point and everything ahead of it on the full spring move. A vertex moves by `D × a`, where `A` is the region
 * alpha behind it on its line and `a = clamp((A - DEAD) / (A(grab) - DEAD), 0, 1)`.
 *
 * [alongTheMove] (iOS, Android API 29+): a square grid laid along the move around the grab point, rebuilt each frame;
 * `A` never falls along a line and the lines run along the move, so no triangle folds. Otherwise (Android API 24–28,
 * `drawBitmapMesh`): the fixed photo grid, integrated along the axis nearest the move; the cross-axis part shrinks by
 * bisection until every triangle keeps [MIN_AREA_RATIO], so a diagonal pull there moves less across.
 * Not thread-safe: drive it from one thread.
 */
internal class MochiMeshDeformer(
    private val physics: MochiPhysicsEngine,
    private val regions: MochiRegions,
    private val maskWidth: Int,
    private val maskHeight: Int,
    val alongTheMove: Boolean,
) {
    private val photoGrid = mochiMeshSpec(physics.width, physics.height)
    private val capacity = if (alongTheMove) (MAX_CELLS + 1) * (MAX_CELLS + 1) else photoGrid.vertexCount
    private val meshes = HashMap<Int, RegionMesh>()

    /** The mesh of moving region [id] after the last [update], or null. */
    fun meshOf(id: Int): RegionMesh? = meshes[id]

    /** The regions were labeled again: their ids changed. */
    fun forget() = meshes.clear()

    /** Recomputes the mesh of each live spring. Call it after each step, spring change and region sync. */
    fun update() {
        meshes.keys.retainAll { physics.indexOf(it) >= 0 }
        for (i in 0 until physics.count) {
            val mesh = meshes.getOrPut(physics.region[i]) { RegionMesh(capacity) }
            if (alongTheMove) layAlongTheMove(mesh, i) else layOnThePhotoGrid(mesh, i)
        }
    }

    /** The original uv under shown uv (u, v) on the layer of region [id], or null off it. */
    fun toOriginal(
        id: Int,
        u: Float,
        v: Float,
    ): Offset? = meshes[id]?.toOriginal(u, v)

    private fun layAlongTheMove(
        mesh: RegionMesh,
        i: Int,
    ) {
        val id = physics.region[i]
        val cx = physics.curX[i]
        val cy = physics.curY[i]
        val d = hypot(cx, cy)
        // Mask pixels are square in physics space, so the physics direction is the mask direction.
        val ex = if (d > 1e-7f) cx / d else 1f
        val ey = if (d > 1e-7f) cy / d else 0f
        val gx = physics.originU[i] * maskWidth
        val gy = physics.originV[i] * maskHeight
        // The box diagonal: the grid covers the region box from any grab point inside it.
        val reach = max(regions.diagonal(id), CELL_PX)
        val n = (2 * ceil(reach / CELL_PX).toInt()).coerceIn(MIN_CELLS, MAX_CELLS)
        val h = 2 * reach / n
        mesh.spec = MeshSpec(n, n)
        for (j in 0..n) {
            val q = -reach + j * h
            var acc = 0f
            for (k in 0..n) {
                val t = -reach + k * h
                val m = j * (n + 1) + k
                if (k > 0) acc += h * regions.alpha(id, gx + (t - 0.5f * h) * ex - q * ey, gy + (t - 0.5f * h) * ey + q * ex)
                mesh.integral[m] = acc
                mesh.base[2 * m] = (gx + t * ex - q * ey) / maskWidth
                mesh.base[2 * m + 1] = (gy + t * ey + q * ex) / maskHeight
            }
        }
        val grab = mesh.integral[(n / 2) * (n + 1) + n / 2]
        move(mesh, grab, cx / physics.scaleX, cy / physics.scaleY, 0f, 0f)
    }

    private fun layOnThePhotoGrid(
        mesh: RegionMesh,
        i: Int,
    ) {
        val id = physics.region[i]
        val cx = physics.curX[i]
        val cy = physics.curY[i]
        if (if (mesh.horizontal) abs(cy) > AXIS_HYSTERESIS * abs(cx) else abs(cx) > AXIS_HYSTERESIS * abs(cy)) {
            mesh.horizontal = !mesh.horizontal
        }
        val cols = photoGrid.cols
        val rows = photoGrid.rows
        mesh.spec = photoGrid
        val forward = if (mesh.horizontal) cx >= 0f else cy >= 0f
        val lines = if (mesh.horizontal) rows else cols
        val steps = if (mesh.horizontal) cols else rows
        val h = (if (mesh.horizontal) maskWidth else maskHeight).toFloat() / steps
        for (line in 0..lines) {
            var acc = 0f
            for (s in 0..steps) {
                // From the rear photo edge toward the move.
                val step = if (forward) s else steps - s
                if (s > 0) {
                    val mid = (if (forward) step - 0.5f else step + 0.5f) * h
                    val across = line * (if (mesh.horizontal) maskHeight else maskWidth).toFloat() / lines
                    acc += h * if (mesh.horizontal) regions.alpha(id, mid, across) else regions.alpha(id, across, mid)
                }
                val m = if (mesh.horizontal) line * (cols + 1) + step else step * (cols + 1) + line
                mesh.integral[m] = acc
            }
        }
        for (m in 0 until photoGrid.vertexCount) {
            mesh.base[2 * m] = (m % (cols + 1)).toFloat() / cols
            mesh.base[2 * m + 1] = (m / (cols + 1)).toFloat() / rows
        }
        // The grab point's own line, from the same edge with the same step.
        val gx = physics.originU[i] * maskWidth
        val gy = physics.originV[i] * maskHeight
        val along = if (mesh.horizontal) gx else gy
        val length = if (forward) along else (if (mesh.horizontal) maskWidth else maskHeight) - along
        var grab = 0f
        var t = 0f
        while (t < length) {
            val part = min(h, length - t)
            val mid = if (forward) t + 0.5f * part else along + length - t - 0.5f * part
            grab += part * if (mesh.horizontal) regions.alpha(id, mid, gy) else regions.alpha(id, gx, mid)
            t += part
        }
        val du = cx / physics.scaleX
        val dv = cy / physics.scaleY
        val mainU = if (mesh.horizontal) du else 0f
        val mainV = if (mesh.horizontal) 0f else dv
        // The cross-axis part folds the grid first; the main part alone only stretches it (spec 4.4절 API 24–28).
        var shear = 1f
        move(mesh, grab, mainU, mainV, du - mainU, dv - mainV)
        if (!keepsArea(mesh)) {
            var fails = 1f
            shear = 0f
            repeat(MAX_SHEAR_TRIES - 1) {
                val mid = 0.5f * (shear + fails)
                move(mesh, grab, mainU, mainV, (du - mainU) * mid, (dv - mainV) * mid)
                if (keepsArea(mesh)) shear = mid else fails = mid
            }
            move(mesh, grab, mainU, mainV, (du - mainU) * shear, (dv - mainV) * shear)
        }
    }

    /** `shown = base + (main + cross) × a` for every vertex, `a` from [RegionMesh.integral] and [grab]. */
    private fun move(
        mesh: RegionMesh,
        grab: Float,
        mainU: Float,
        mainV: Float,
        crossU: Float,
        crossV: Float,
    ) {
        val norm = max(DEAD + 2f, grab) - DEAD
        for (m in 0 until mesh.spec.vertexCount) {
            val a = ((mesh.integral[m] - DEAD) / norm).coerceIn(0f, 1f)
            mesh.shown[2 * m] = mesh.base[2 * m] + (mainU + crossU) * a
            mesh.shown[2 * m + 1] = mesh.base[2 * m + 1] + (mainV + crossV) * a
        }
    }

    /** Whether both drawn triangles of every cell keep [MIN_AREA_RATIO] of their original area, the same way round. */
    private fun keepsArea(mesh: RegionMesh): Boolean {
        val cols = mesh.spec.cols
        val stride = cols + 1
        val s = mesh.shown
        // An original drawn triangle has the cross product -1 / (cols × rows) in uv.
        val least = -MIN_AREA_RATIO / (cols.toFloat() * mesh.spec.rows)
        for (r in 0 until mesh.spec.rows) {
            for (c in 0 until cols) {
                val k00 = r * stride + c
                val k01 = k00 + stride
                val k11 = k01 + 1
                val k10 = k00 + 1
                val a = cross(s[2 * k00], s[2 * k00 + 1], s[2 * k01], s[2 * k01 + 1], s[2 * k11], s[2 * k11 + 1])
                val b = cross(s[2 * k00], s[2 * k00 + 1], s[2 * k11], s[2 * k11 + 1], s[2 * k10], s[2 * k10 + 1])
                // NaN fails this test.
                if (!(a <= least && b <= least)) return false
            }
        }
        return true
    }
}

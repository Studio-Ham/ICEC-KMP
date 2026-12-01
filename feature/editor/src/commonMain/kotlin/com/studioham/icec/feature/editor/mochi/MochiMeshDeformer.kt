package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.geometry.Offset
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The mesh and its anti-fold guard: docs/specs/mochi-elastic.md 4.4절.

private const val SHORT_SIDE_CELLS = 40
private const val LONG_SIDE_MAX_CELLS = 60
private const val EDGE_FADE = 0.02f
private const val MIN_AREA_RATIO = 0.15f
private const val MAX_FOLD_TRIES = 8

/** 40 cells on the short side, at most 60 on the long side (spec 4.1절). */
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
 * Moves a regular mesh over the photo by the springs of [physics] (spec 4.4절). It keeps the outer vertices still and
 * every cell triangle, on both diagonals, at 15% of its area or more (AC-07). All buffers are allocated once.
 * Not thread-safe: drive it from one thread.
 */
internal class MochiMeshDeformer(
    private val physics: MochiPhysicsEngine,
) {
    val mesh = mochiMeshSpec(physics.width, physics.height)
    private val cols = mesh.cols
    private val rows = mesh.rows
    private val stride = cols + 1

    /** `(du, dv)` per vertex, row-major, in 0..1 photo units: the shown mesh. */
    val displacementUv = FloatArray(mesh.vertexCount * 2)
    private val candidate = FloatArray(mesh.vertexCount * 2)

    /** 0 on the outer vertices, a smoothstep to 1 over 2% of the short side. */
    private val edgeWeight =
        FloatArray(mesh.vertexCount) { k ->
            val x = (k % stride).toFloat() / cols * physics.scaleX
            val y = (k / stride).toFloat() / rows * physics.scaleY
            val edge = min(min(x, physics.scaleX - x), min(y, physics.scaleY - y))
            val s = (edge / EDGE_FADE).coerceIn(0f, 1f)
            s * s * (3f - 2f * s)
        }

    // This update's spring terms, physics space.
    private val springX = FloatArray(MAX_SPRINGS)
    private val springY = FloatArray(MAX_SPRINGS)
    private val springRadius = FloatArray(MAX_SPRINGS)
    private val springWeight = FloatArray(MAX_SPRINGS)
    private val springLength = FloatArray(MAX_SPRINGS)

    // Vertex rects, inclusive; empty when left > right. `shown` holds every non-zero vertex of [displacementUv].
    private var shownLeft = Int.MAX_VALUE
    private var shownTop = Int.MAX_VALUE
    private var shownRight = Int.MIN_VALUE
    private var shownBottom = Int.MIN_VALUE
    private var boxLeft = 0
    private var boxTop = 0
    private var boxRight = 0
    private var boxBottom = 0

    private var bestScore = 0f
    private var bestU = 0f
    private var bestV = 0f

    /**
     * Recomputes [displacementUv] from the current springs, only over the vertices this or the last update touched.
     * The [mask] vertex weights scale every vertex, so a vertex of weight 0 never moves (AC-04). Each spring's
     * strength is its ramp times the mask weight at its origin. Call it after each [MochiPhysicsEngine.step], after a
     * spring change, and after a [MochiMaskBuffer.flush] that returns true.
     */
    fun update(mask: MochiMaskBuffer) {
        val sx = physics.scaleX
        val sy = physics.scaleY
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var bottom = Int.MIN_VALUE
        for (i in 0 until physics.count) {
            val a = physics.ramp[i] * mask.weightAt(physics.originU[i], physics.originV[i])
            springWeight[i] = a
            if (a == 0f) continue
            val x = physics.originU[i] * sx
            val y = physics.originV[i] * sy
            val length = hypot(physics.curX[i], physics.curY[i])
            val r = SPRING_RADIUS * (1f + 0.30f * (length / MAX_DELTA).coerceIn(0f, 1f))
            springX[i] = x
            springY[i] = y
            springRadius[i] = r
            springLength[i] = length
            left = min(left, floor((x - r) / sx * cols).toInt().coerceIn(0, cols))
            right = max(right, ceil((x + r) / sx * cols).toInt().coerceIn(0, cols))
            top = min(top, floor((y - r) / sy * rows).toInt().coerceIn(0, rows))
            bottom = max(bottom, ceil((y + r) / sy * rows).toInt().coerceIn(0, rows))
        }
        if (left > right) {
            // At rest: the last area goes back to exactly 0f, never through the fold guard (spec 4.4절 정지 상태 원본 일치).
            resetShown()
            return
        }
        boxLeft = min(left, shownLeft)
        boxTop = min(top, shownTop)
        boxRight = max(right, shownRight)
        boxBottom = max(bottom, shownBottom)

        for (r in boxTop..boxBottom) {
            for (c in boxLeft..boxRight) {
                val k = r * stride + c
                val weight = edgeWeight[k] * mask.vertexWeights[k]
                var dx = 0f
                var dy = 0f
                if (weight > 0f) {
                    val x = c.toFloat() / cols * sx
                    val y = r.toFloat() / rows * sy
                    var sum = 0f
                    for (i in 0 until physics.count) {
                        val a = springWeight[i]
                        if (a == 0f) continue
                        val ox = x - springX[i]
                        val oy = y - springY[i]
                        val d = hypot(ox, oy)
                        val t = d / springRadius[i]
                        if (t >= 1f) continue
                        val w = (1f - t * t * (3f - 2f * t)) * a
                        sum += w
                        dx += w * physics.curX[i]
                        dy += w * physics.curY[i]
                        if (d > 1e-6f) {
                            // Radial bulge, strongest at t = 1/3.
                            val b = a * BULGE * springLength[i] * 6.75f * t * (1f - t) * (1f - t) / d
                            dx += b * ox
                            dy += b * oy
                        }
                    }
                    val scale = weight / max(1f, sum)
                    dx *= scale
                    dy *= scale
                }
                candidate[2 * k] = dx / sx
                candidate[2 * k + 1] = dy / sy
            }
        }

        var alpha = 1f
        repeat(MAX_FOLD_TRIES) {
            if (keepsArea(alpha)) {
                for (r in boxTop..boxBottom) {
                    for (c in boxLeft..boxRight) {
                        val k = 2 * (r * stride + c)
                        displacementUv[k] = alpha * candidate[k]
                        displacementUv[k + 1] = alpha * candidate[k + 1]
                    }
                }
                shownLeft = left
                shownTop = top
                shownRight = right
                shownBottom = bottom
                return
            }
            alpha *= 0.5f
        }
        // Every scale folds a triangle: keep the last valid mesh, unless it moves a vertex the mask now holds still.
        for (r in shownTop..shownBottom) {
            for (c in shownLeft..shownRight) {
                val k = r * stride + c
                if (mask.vertexWeights[k] == 0f && (displacementUv[2 * k] != 0f || displacementUv[2 * k + 1] != 0f)) {
                    resetShown()
                    return
                }
            }
        }
    }

    /** Writes 0f over the shown area: the original mesh. */
    private fun resetShown() {
        for (r in shownTop..shownBottom) {
            for (c in shownLeft..shownRight) {
                val k = 2 * (r * stride + c)
                displacementUv[k] = 0f
                displacementUv[k + 1] = 0f
            }
        }
        shownLeft = Int.MAX_VALUE
        shownTop = Int.MAX_VALUE
        shownRight = Int.MIN_VALUE
        shownBottom = Int.MIN_VALUE
    }

    /**
     * The original point under the shown photo point (u, v): barycentric coordinates in the deformed triangle that
     * holds it, applied to the same original triangle (spec 4.4절). Outside the deformed area it is (u, v) itself.
     */
    fun toOriginal(
        u: Float,
        v: Float,
    ): Offset {
        if (shownLeft > shownRight) return Offset(u, v)
        val inside =
            u >= shownLeft.toFloat() / cols &&
                u <= shownRight.toFloat() / cols &&
                v >= shownTop.toFloat() / rows &&
                v <= shownBottom.toFloat() / rows
        if (!inside) return Offset(u, v)
        bestScore = -Float.MAX_VALUE
        bestU = u
        bestV = v
        // The rect border stays still, so the deformed rect covers the same area once, without overlaps (AC-07).
        for (r in shownTop until shownBottom) {
            for (c in shownLeft until shownRight) {
                val k00 = r * stride + c
                val k10 = k00 + 1
                val k01 = k00 + stride
                val k11 = k01 + 1
                // The drawn triangles of mochiMeshIndices.
                tryTriangle(k00, k01, k11, u, v)
                tryTriangle(k00, k11, k10, u, v)
                if (bestScore >= 0f) return Offset(bestU, bestV)
            }
        }
        // Float rounding on an edge: the closest triangle.
        return Offset(bestU, bestV)
    }

    private fun tryTriangle(
        k0: Int,
        k1: Int,
        k2: Int,
        u: Float,
        v: Float,
    ) {
        val x0 = shownU(k0)
        val y0 = shownV(k0)
        val x1 = shownU(k1)
        val y1 = shownV(k1)
        val x2 = shownU(k2)
        val y2 = shownV(k2)
        val area = cross(x0, y0, x1, y1, x2, y2)
        val l0 = cross(u, v, x1, y1, x2, y2) / area
        val l1 = cross(x0, y0, u, v, x2, y2) / area
        val l2 = 1f - l0 - l1
        val score = min(l0, min(l1, l2))
        if (score <= bestScore) return
        bestScore = score
        bestU = l0 * baseU(k0) + l1 * baseU(k1) + l2 * baseU(k2)
        bestV = l0 * baseV(k0) + l1 * baseV(k1) + l2 * baseV(k2)
    }

    private fun baseU(k: Int) = (k % stride).toFloat() / cols

    private fun baseV(k: Int) = (k / stride).toFloat() / rows

    private fun shownU(k: Int) = baseU(k) + displacementUv[2 * k]

    private fun shownV(k: Int) = baseV(k) + displacementUv[2 * k + 1]

    /** Whether `alpha * candidate` keeps all 4 diagonal triangles of every cell next to the box at 15% area or more. */
    private fun keepsArea(alpha: Float): Boolean {
        // Original cells all have the cross product 1 / (cols * rows) in UV; the ratio ignores the aspect.
        val minCross = MIN_AREA_RATIO / (cols.toFloat() * rows)
        for (r in max(0, boxTop - 1)..min(rows - 1, boxBottom)) {
            for (c in max(0, boxLeft - 1)..min(cols - 1, boxRight)) {
                val x00 = candidateU(c, r, alpha)
                val y00 = candidateV(c, r, alpha)
                val x10 = candidateU(c + 1, r, alpha)
                val y10 = candidateV(c + 1, r, alpha)
                val x01 = candidateU(c, r + 1, alpha)
                val y01 = candidateV(c, r + 1, alpha)
                val x11 = candidateU(c + 1, r + 1, alpha)
                val y11 = candidateV(c + 1, r + 1, alpha)
                val smallest =
                    minOf(
                        minOf(cross(x00, y00, x10, y10, x01, y01), cross(x01, y01, x10, y10, x11, y11)),
                        minOf(cross(x00, y00, x10, y10, x11, y11), cross(x00, y00, x11, y11, x01, y01)),
                    )
                // NaN fails this test, so a non-finite offset is never shown.
                if (!(smallest >= minCross)) return false
            }
        }
        return true
    }

    private fun inBox(
        c: Int,
        r: Int,
    ) = c in boxLeft..boxRight && r in boxTop..boxBottom

    private fun candidateU(
        c: Int,
        r: Int,
        alpha: Float,
    ): Float {
        val k = 2 * (r * stride + c)
        return c.toFloat() / cols + if (inBox(c, r)) alpha * candidate[k] else displacementUv[k]
    }

    private fun candidateV(
        c: Int,
        r: Int,
        alpha: Float,
    ): Float {
        val k = 2 * (r * stride + c) + 1
        return r.toFloat() / rows + if (inBox(c, r)) alpha * candidate[k] else displacementUv[k]
    }
}

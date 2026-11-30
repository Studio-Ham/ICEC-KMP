package com.studioham.icec.feature.editor.mochi

import com.studioham.icec.face.FaceBounds
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class MochiMeshDeformerTest {
    private var now = 0L

    private fun MochiMeshDeformer.u(k: Int) = (k % (mesh.cols + 1)).toFloat() / mesh.cols + displacementUv[2 * k]

    private fun MochiMeshDeformer.v(k: Int) = (k / (mesh.cols + 1)).toFloat() / mesh.rows + displacementUv[2 * k + 1]

    private fun MochiMeshDeformer.maxDelta(): Float {
        var m = 0f
        for (d in displacementUv) m = max(m, abs(d))
        return m
    }

    /** The smallest signed area over the 4 diagonal triangles of every cell, as a share of the original. */
    private fun MochiMeshDeformer.minAreaRatio(): Float {
        val cols = mesh.cols
        val original = 1f / (cols.toFloat() * mesh.rows)
        var smallest = Float.MAX_VALUE
        for (r in 0 until mesh.rows) {
            for (c in 0 until cols) {
                val k00 = r * (cols + 1) + c
                val k10 = k00 + 1
                val k01 = k00 + cols + 1
                val k11 = k01 + 1
                for ((a, b, d) in listOf(Triple(k00, k10, k01), Triple(k01, k10, k11), Triple(k00, k10, k11), Triple(k00, k11, k01))) {
                    val area = (u(b) - u(a)) * (v(d) - v(a)) - (v(b) - v(a)) * (u(d) - u(a))
                    smallest = min(smallest, area / original)
                }
            }
        }
        return smallest
    }

    private fun MochiMeshDeformer.assertBorderStill() {
        val cols = mesh.cols
        for (k in 0 until mesh.vertexCount) {
            val c = k % (cols + 1)
            val r = k / (cols + 1)
            if (c == 0 || c == cols || r == 0 || r == mesh.rows) {
                assertTrue(displacementUv[2 * k] == 0f && displacementUv[2 * k + 1] == 0f, "border vertex $c, $r moved")
            }
        }
    }

    private fun frame(
        engine: MochiPhysicsEngine,
        deformer: MochiMeshDeformer,
        mask: MochiMaskBuffer? = null,
    ) {
        now += 16_666_667L
        engine.step(now)
        deformer.update(mask)
    }

    private fun settle(
        engine: MochiPhysicsEngine,
        deformer: MochiMeshDeformer,
        mask: MochiMaskBuffer? = null,
    ) {
        repeat(120) { frame(engine, deformer, mask) }
    }

    @Test
    fun meshSpecHasFortyCellsOnTheShortSideAndAtMostSixty() {
        assertEquals(MeshSpec(40, 40), mochiMeshSpec(1000, 1000))
        assertEquals(MeshSpec(40, 53), mochiMeshSpec(3000, 4000))
        assertEquals(MeshSpec(53, 40), mochiMeshSpec(4000, 3000))
        assertEquals(MeshSpec(40, 60), mochiMeshSpec(1000, 3000))
        assertEquals(MeshSpec(60, 40), mochiMeshSpec(10000, 2000))
        assertEquals(2501, MeshSpec(40, 60).vertexCount)
        assertTrue(MeshSpec(40, 60).vertexCount <= Short.MAX_VALUE)
        assertFailsWith<IllegalArgumentException> { MeshSpec(200, 200) }
    }

    @Test
    fun aDragMovesTheMeshInTheFirstFrame() {
        val engine = MochiPhysicsEngine(1200, 900)
        val deformer = MochiMeshDeformer(engine)
        engine.grab(0.5f, 0.5f, 0.5f, 0.5f)
        engine.step(0L)
        engine.drag(0.6f, 0.5f)
        engine.step(16_666_667L)
        deformer.update(null)

        assertTrue(deformer.maxDelta() > 0f)
        deformer.assertBorderStill()
    }

    @Test
    fun maxParamsWithEightOverlappingPinsKeepEveryTriangleAndTheBorder() {
        var largest = 0f
        for ((width, height) in listOf(1000 to 1000, 1200 to 900)) {
            val engine = MochiPhysicsEngine(width, height)
            engine.params = MochiParams(intensity = 1f, radiusRatio = 0.30f)
            val deformer = MochiMeshDeformer(engine)

            fun check() {
                frame(engine, deformer)
                assertTrue(deformer.minAreaRatio() >= 0.15f - 1e-4f, "area ${deformer.minAreaRatio()}, $width x $height")
                deformer.assertBorderStill()
                largest = max(largest, deformer.maxDelta())
            }

            fun drag(
                u: Float,
                v: Float,
                du: Float,
                dv: Float,
            ) {
                assertTrue(engine.grab(u, v, u, v))
                for (step in 1..10) {
                    engine.drag(u + du * step / 10, v + dv * step / 10)
                    check()
                }
                engine.release()
                repeat(20) { check() }
            }

            // Eight pins 0.19 apart on a ring, pulled hard into the center: they all overlap and squeeze it.
            val ring = List(8) { i -> (0.5f + 0.25f * cos(i * PI / 4).toFloat()) to (0.5f + 0.25f * sin(i * PI / 4).toFloat()) }
            for ((u, v) in ring) drag(u, v, 0.5f - u, 0.5f - v)
            assertEquals(8, engine.pinCount)
            // Regrab them and twist the ring.
            for ((u, v) in ring) drag(u, v, -(v - 0.5f), u - 0.5f)
            // Then pull them out to the border.
            for ((u, v) in ring) drag(u, v, (u - 0.5f) * 3f, (v - 0.5f) * 3f)
            repeat(60) { check() }

            // Pins at the border, pulled out and along it.
            engine.restore(emptyList())
            val border =
                listOf(
                    0.04f to 0.5f,
                    0.96f to 0.5f,
                    0.5f to 0.04f,
                    0.5f to 0.96f,
                    0.04f to 0.04f,
                    0.96f to 0.96f,
                    0.04f to 0.96f,
                    0.96f to 0.04f,
                )
            for ((u, v) in border) drag(u, v, (u - 0.5f) * 0.6f + (v - 0.5f) * 0.3f, (v - 0.5f) * 0.6f - (u - 0.5f) * 0.3f)
            assertEquals(8, engine.pinCount)
            repeat(60) { check() }
        }
        assertTrue(largest > 0.05f, "the mesh moved $largest")
    }

    @Test
    fun toOriginalInvertsTheShownMesh() {
        val engine = MochiPhysicsEngine(1000, 800) // a 50 x 40 mesh: (0.5, 0.5) is vertex (25, 20)
        val deformer = MochiMeshDeformer(engine)
        assertEquals(0.3f, deformer.toOriginal(0.3f, 0.6f).x)
        engine.grab(0.5f, 0.5f, 0.5f, 0.5f)
        engine.drag(0.58f, 0.53f)
        engine.release()
        settle(engine, deformer)
        assertTrue(deformer.maxDelta() > 0.02f)

        val cols = deformer.mesh.cols
        for (k in 0 until deformer.mesh.vertexCount step 3) {
            val original = deformer.toOriginal(deformer.u(k), deformer.v(k))
            assertEquals((k % (cols + 1)).toFloat() / cols, original.x, 1e-4f, "vertex $k")
            assertEquals((k / (cols + 1)).toFloat() / deformer.mesh.rows, original.y, 1e-4f, "vertex $k")
        }

        // The centroid of a drawn triangle (top-left, bottom-left, bottom-right) maps to the centroid of the original one.
        val k00 = 22 * (cols + 1) + 27
        val k01 = k00 + cols + 1
        val k11 = k01 + 1
        val centroid =
            deformer.toOriginal(
                (deformer.u(k00) + deformer.u(k01) + deformer.u(k11)) / 3,
                (deformer.v(k00) + deformer.v(k01) + deformer.v(k11)) / 3,
            )
        assertEquals((27 + 27 + 28) / 3f / cols, centroid.x, 1e-4f)
        assertEquals((22 + 23 + 23) / 3f / deformer.mesh.rows, centroid.y, 1e-4f)

        // Outside the deformed area the point stays.
        val corner = deformer.toOriginal(0.02f, 0.97f)
        assertEquals(0.02f, corner.x)
        assertEquals(0.97f, corner.y)

        // A finger on the moved pin finds its origin, so the grab regrabs it (AC-04).
        val pin = 20 * (cols + 1) + 25
        val origin = deformer.toOriginal(deformer.u(pin), deformer.v(pin))
        assertTrue(engine.grab(origin.x, origin.y, deformer.u(pin), deformer.v(pin)))
        assertEquals(0, engine.dragIndex)
        assertEquals(1, engine.pinCount)
    }

    @Test
    fun toOriginalSplitsCellsLikeDrawBitmapMesh() {
        // AOSP SkiaCanvas::drawBitmapMesh cuts each cell from top-left to bottom-right; drawVertices takes the same indices.
        assertEquals(listOf(0, 2, 3, 0, 3, 1), mochiMeshIndices(MeshSpec(1, 1)))
        val engine = MochiPhysicsEngine(1000, 800) // a 50 x 40 mesh: (0.5, 0.5) is vertex (25, 20)
        val deformer = MochiMeshDeformer(engine)
        engine.grab(0.5f, 0.5f, 0.5f, 0.5f)
        engine.drag(0.58f, 0.53f)
        engine.release()
        settle(engine, deformer)

        val cols = deformer.mesh.cols
        val rows = deformer.mesh.rows
        var worst = 0f
        for (r in 17 until 24) {
            for (c in 22 until 29) {
                val k00 = r * (cols + 1) + c
                val k01 = k00 + cols + 1
                val k11 = k01 + 1
                // (0.3, 0.6) of the cell lies in the lower-left triangle (TL, BL, BR): weights 0.4, 0.3, 0.3.
                val shown =
                    deformer.toOriginal(
                        0.4f * deformer.u(k00) + 0.3f * deformer.u(k01) + 0.3f * deformer.u(k11),
                        0.4f * deformer.v(k00) + 0.3f * deformer.v(k01) + 0.3f * deformer.v(k11),
                    )
                worst = max(worst, max(abs(shown.x - (c + 0.3f) / cols), abs(shown.y - (r + 0.6f) / rows)))
            }
        }
        assertTrue(worst < 1e-5f, "toOriginal off the drawn triangles by $worst")
    }

    @Test
    fun theAreaGuardRejectsNonFiniteOffsets() {
        val engine = MochiPhysicsEngine(1000, 1000)
        engine.restore(listOf(PinnedDeformPoint(0.5f, 0.5f, 0.05f, 0f)))
        val deformer = MochiMeshDeformer(engine)
        deformer.update(null)
        val valid = deformer.displacementUv.copyOf()

        engine.curX[0] = Float.NaN
        deformer.update(null)

        assertContentEquals(valid, deformer.displacementUv) // the last valid mesh stays
    }

    @Test
    fun fixedAreasStayStillAndKeptPinsComeBackWhenTheMaskClears() {
        val engine = MochiPhysicsEngine(400, 400)
        val deformer = MochiMeshDeformer(engine)
        val mask = MochiMaskBuffer(400, 400, deformer.mesh)
        for (u in listOf(0.25f, 0.75f)) {
            engine.grab(u, 0.5f, u, 0.5f)
            engine.drag(u + 0.1f, 0.5f)
            engine.release()
        }
        settle(engine, deformer, mask)
        val right = 20 * (deformer.mesh.cols + 1) + 32 // (0.8, 0.5), by the right pin
        assertTrue(abs(deformer.displacementUv[2 * right]) > 0.01f)

        // Paint only an ellipse around the left pin: the right pin stays in the list but moves nothing (D4).
        assertTrue(mask.fillFaces(listOf(FaceBounds(0.05f, 0.2f, 0.45f, 0.8f))))
        assertTrue(mask.flush())
        deformer.update(mask)

        assertEquals(2, engine.pinCount)
        var moved = 0
        for (k in 0 until deformer.mesh.vertexCount) {
            val du = deformer.displacementUv[2 * k]
            val dv = deformer.displacementUv[2 * k + 1]
            if (mask.vertexWeights[k] == 0f) {
                assertTrue(du == 0f && dv == 0f, "fixed vertex $k moved")
            } else if (du != 0f) {
                moved++
            }
        }
        assertTrue(moved > 0)
        assertTrue(deformer.displacementUv[2 * right] == 0f)
        val saved = deformer.snapshot()

        // Clearing the mask deforms the whole photo again.
        mask.clear()
        assertTrue(mask.flush())
        deformer.update(mask)
        assertTrue(abs(deformer.displacementUv[2 * right]) > 0.01f)
        assertTrue(saved.displacementUv[2 * right] == 0f, "the snapshot is a copy")
        assertContentEquals(deformer.displacementUv, deformer.snapshot().displacementUv)
    }
}

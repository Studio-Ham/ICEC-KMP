package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.geometry.Offset
import com.studioham.icec.face.FaceBounds
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

// docs/specs/mochi-elastic.md 4.4절 and the MochiMeshDeformerTest row of the test plan.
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

    /** A mask painted everywhere: every vertex weight is 1. */
    private fun fullMask(deformer: MochiMeshDeformer): MochiMaskBuffer {
        val mask = MochiMaskBuffer(1000, 1000, deformer.mesh)
        mask.restore(ByteArray(mask.width * mask.height) { -1 })
        mask.flush()
        return mask
    }

    private fun frame(
        engine: MochiPhysicsEngine,
        deformer: MochiMeshDeformer,
        mask: MochiMaskBuffer,
        nanos: Long = 16_666_667L,
    ) {
        now += nanos
        engine.step(now)
        deformer.update(mask)
    }

    /** The shown point of original (u, v): the drawn triangle that holds it, the same as drawBitmapMesh. */
    private fun MochiMeshDeformer.forward(
        u: Float,
        v: Float,
    ): Offset {
        val cols = mesh.cols
        val rows = mesh.rows
        val c = min(floor(u * cols).toInt(), cols - 1)
        val r = min(floor(v * rows).toInt(), rows - 1)
        val fx = u * cols - c
        val fy = v * rows - r
        val k00 = r * (cols + 1) + c
        val k11 = k00 + cols + 2
        // The lower-left triangle (TL, BL, BR) when fy >= fx, else the upper-right one (TL, TR, BR).
        val mid = if (fy >= fx) k00 + cols + 1 else k00 + 1
        val wMid = abs(fy - fx)
        val wBr = min(fx, fy)
        val wTl = 1f - wMid - wBr
        return Offset(
            wTl * u(k00) + wMid * u(mid) + wBr * u(k11),
            wTl * v(k00) + wMid * v(mid) + wBr * v(k11),
        )
    }

    /**
     * The largest vertex move between two meshes in screen px for a 1,000 px photo: at 1x, at 4x around the center,
     * and at 4x over the vertices on screen.
     */
    private fun MochiMeshDeformer.jump(before: FloatArray): Triple<Float, Float, Float> {
        var all = 0f
        var visible = 0f
        for (k in 0 until mesh.vertexCount) {
            val d = hypot(displacementUv[2 * k] - before[2 * k], displacementUv[2 * k + 1] - before[2 * k + 1]) * 1000f
            all = max(all, d)
            val x = (u(k) - 0.5f) * 4f
            val y = (v(k) - 0.5f) * 4f
            if (abs(x) <= 0.5f && abs(y) <= 0.5f) visible = max(visible, d * 4f)
        }
        return Triple(all, all * 4f, visible)
    }

    @Test
    fun meshSpecHasFortyCellsOnTheShortSideAndAtMostSixty() {
        assertEquals(MeshSpec(40, 40), mochiMeshSpec(1000, 1000))
        assertEquals(MeshSpec(40, 53), mochiMeshSpec(3000, 4000))
        assertEquals(MeshSpec(53, 40), mochiMeshSpec(4000, 3000))
        assertEquals(MeshSpec(40, 60), mochiMeshSpec(1000, 3000))
        assertEquals(MeshSpec(60, 40), mochiMeshSpec(10000, 2000))
        assertEquals(2501, MeshSpec(40, 60).vertexCount)
        assertFailsWith<IllegalArgumentException> { MeshSpec(200, 200) }
    }

    @Test
    fun aDragMovesTheMeshInTheFirstFrame() {
        val engine = MochiPhysicsEngine(1000, 1000)
        val deformer = MochiMeshDeformer(engine)
        val mask = fullMask(deformer)
        engine.grab(0.5f, 0.5f, 0.5f, 0.5f)
        engine.drag(0.6f, 0.5f)
        frame(engine, deformer, mask)
        assertTrue(deformer.maxDelta() > 0f)
        deformer.assertBorderStill()
    }

    @Test
    fun unpaintedVerticesNeverMoveAndRestIsExactlyTheOriginal() {
        val engine = MochiPhysicsEngine(400, 400)
        val deformer = MochiMeshDeformer(engine)
        val mask = MochiMaskBuffer(400, 400, deformer.mesh)
        assertTrue(mask.fillFaces(listOf(FaceBounds(0.05f, 0.2f, 0.45f, 0.8f))))
        assertTrue(mask.flush())
        deformer.update(mask)
        engine.grab(0.25f, 0.5f, 0.25f, 0.5f)
        var moved = false
        for (step in 1..90) {
            if (step <= 10) engine.drag(0.25f + 0.02f * step, 0.5f)
            if (step == 11) engine.release()
            frame(engine, deformer, mask)
            for (k in 0 until deformer.mesh.vertexCount) {
                val du = deformer.displacementUv[2 * k]
                val dv = deformer.displacementUv[2 * k + 1]
                if (mask.vertexWeights[k] == 0f) assertTrue(du == 0f && dv == 0f, "unpainted vertex $k moved at step $step")
                if (du != 0f) moved = true
            }
        }
        assertTrue(moved)
        assertTrue(!engine.isActive, "settled")
        assertTrue(deformer.displacementUv.all { it == 0f }, "every offset is 0f at rest")
    }

    @Test
    fun maxPullsRegrabsAndTakeoversKeepEveryTriangleAndTheBorder() {
        var largest = 0f
        for ((width, height) in listOf(1000 to 1000, 1200 to 900)) {
            val engine = MochiPhysicsEngine(width, height)
            val deformer = MochiMeshDeformer(engine)
            val mask = fullMask(deformer)

            fun check() {
                frame(engine, deformer, mask)
                assertTrue(deformer.minAreaRatio() >= 0.15f - 1e-4f, "area ${deformer.minAreaRatio()}, $width x $height")
                deformer.assertBorderStill()
                largest = max(largest, deformer.maxDelta())
            }

            fun pull(
                u: Float,
                v: Float,
                du: Float,
                dv: Float,
            ) {
                assertTrue(engine.grab(u, v, u, v))
                for (step in 1..6) {
                    engine.drag(u + du * step / 6, v + dv * step / 6)
                    check()
                }
                engine.release()
                check()
            }

            // Eight springs on a ring, pulled hard into the center: they overlap and squeeze it.
            val ring = List(8) { i -> (0.5f + 0.25f * cos(i * PI / 4).toFloat()) to (0.5f + 0.25f * sin(i * PI / 4).toFloat()) }
            for ((u, v) in ring) pull(u, v, 0.5f - u, 0.5f - v)
            // Regrab them during the rebound and twist the ring, then pull them out to the border.
            for ((u, v) in ring) pull(u, v, -(v - 0.5f), u - 0.5f)
            for ((u, v) in ring) pull(u, v, (u - 0.5f) * 3f, (v - 0.5f) * 3f)
            // New places at the cap take slots.
            while (engine.count < MAX_SPRINGS) engine.addReleased(0.3f + 0.05f * engine.count, 0.7f, 0.05f, 0.02f, 1f, 0f)
            for ((u, v) in listOf(0.04f to 0.5f, 0.96f to 0.5f, 0.5f to 0.04f, 0.5f to 0.96f)) {
                pull(
                    u,
                    v,
                    (u - 0.5f) * 0.6f,
                    (v - 0.5f) * 0.6f,
                )
            }
            repeat(60) { check() }
        }
        assertTrue(largest > 0.05f, "the mesh moved $largest")
    }

    /** Spec 자리 넘김 검증 정지 재잡기: same point and a neighbour, the next frame moves no vertex 1 screen px. */
    @Test
    fun aStillRegrabMovesNoVertexAScreenPixel() {
        for (offset in listOf(0f, 0.08f)) {
            val engine = MochiPhysicsEngine(1000, 1000)
            val deformer = MochiMeshDeformer(engine)
            val mask = fullMask(deformer)
            engine.pulse(0.5f, 0.5f)
            repeat(2) { frame(engine, deformer, mask) }
            val before = deformer.displacementUv.copyOf()
            val finger = deformer.forward(0.5f + offset, 0.5f)
            val origin = deformer.toOriginal(finger.x, finger.y)
            assertTrue(engine.grab(origin.x, origin.y, finger.x, finger.y))
            frame(engine, deformer, mask)
            val (jump) = deformer.jump(before)
            assertTrue(jump <= 1f, "still regrab +$offset moved a vertex $jump px")
        }
    }

    /** Spec 자리 넘김 검증, 주입 테스트: the vertex jump of the takeover, recorded in px. */
    @Test
    fun theInjectedTakeoverJumpIsRecorded() {
        val engine = MochiPhysicsEngine(1000, 1000)
        val deformer = MochiMeshDeformer(engine)
        val mask = fullMask(deformer)
        val points = listOf(0.25f, 0.5f, 0.75f).flatMap { v -> listOf(0.25f, 0.5f, 0.75f).map { u -> u to v } }
        points.take(8).forEachIndexed { i, (u, v) ->
            when (i) {
                0 -> engine.addReleased(u, v, 0.01f, 0f, 0f, 0f)
                1 -> engine.addReleased(u, v, 0.001f, 0f, 1f, 0f)
                else -> engine.addReleased(u, v, 0.02f, 0f, 0f, 0f)
            }
        }
        deformer.update(mask)
        val before = deformer.displacementUv.copyOf()
        assertTrue(engine.grab(points[8].first, points[8].second, points[8].first, points[8].second))
        deformer.update(mask)
        val (x1, x4, visible) = deformer.jump(before)
        println("Takeover injection: 1x $x1 px, 4x $x4 px, 4x on screen $visible px")
        assertTrue(x1 > 0f && x1.isFinite())
        assertTrue(deformer.minAreaRatio() >= 0.15f - 1e-4f)
    }

    /** Spec 자리 넘김 검증, 포인터 재현 테스트: 9 grabs 1/30s apart, each pulled 0.15 right and let go after 1/60s. */
    @Test
    fun thePointerTakeoverReplayIsRecorded() {
        for (hz in listOf(60, 120)) {
            now = 0L
            val engine = MochiPhysicsEngine(1000, 1000)
            val deformer = MochiMeshDeformer(engine)
            val mask = fullMask(deformer)
            val period = 1_000_000_000L / hz
            val points = listOf(0.25f, 0.5f, 0.75f).flatMap { v -> listOf(0.25f, 0.5f, 0.75f).map { u -> u to v } }
            val releases = mutableListOf<String>()
            var springsBeforeNinth = 0
            var jump = Triple(0f, 0f, 0f)
            points.forEachIndexed { i, (u, v) ->
                val finger = deformer.forward(u, v)
                val origin = deformer.toOriginal(finger.x, finger.y)
                if (i == 8) springsBeforeNinth = engine.count
                val before = deformer.displacementUv.copyOf()
                assertTrue(engine.grab(origin.x, origin.y, finger.x, finger.y), "grab $i")
                if (i == 8) {
                    deformer.update(mask)
                    jump = deformer.jump(before)
                }
                engine.drag(finger.x + 0.15f, finger.y)
                repeat(hz / 60) { frame(engine, deformer, mask, period) }
                val d = engine.dragIndex
                releases += "|cur| ${hypot(engine.curX[d], engine.curY[d])} |vel| ${hypot(engine.velX[d], engine.velY[d])}"
                engine.release()
                repeat(hz / 60) { frame(engine, deformer, mask, period) }
                assertTrue(deformer.minAreaRatio() >= 0.15f - 1e-4f)
            }
            println("Takeover replay ${hz}Hz: springs before the 9th grab $springsBeforeNinth, jump 1x ${jump.first} px, ")
            println("  4x ${jump.second} px, 4x on screen ${jump.third} px; releases ${releases.joinToString()}")
            assertTrue(jump.first.isFinite())
        }
    }

    @Test
    fun toOriginalInvertsTheShownMesh() {
        val engine = MochiPhysicsEngine(1000, 800) // a 50 x 40 mesh: (0.5, 0.5) is vertex (25, 20)
        val deformer = MochiMeshDeformer(engine)
        val mask = fullMask(deformer)
        assertEquals(0.3f, deformer.toOriginal(0.3f, 0.6f).x)
        engine.grab(0.5f, 0.5f, 0.5f, 0.5f)
        engine.drag(0.58f, 0.53f)
        repeat(60) { frame(engine, deformer, mask) } // a held drag rests on its target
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
        // forward() and toOriginal() are inverses.
        val there = deformer.forward(0.52f, 0.47f)
        val back = deformer.toOriginal(there.x, there.y)
        assertEquals(0.52f, back.x, 1e-5f)
        assertEquals(0.47f, back.y, 1e-5f)
    }

    @Test
    fun toOriginalSplitsCellsLikeDrawBitmapMesh() {
        // AOSP SkiaCanvas::drawBitmapMesh cuts each cell from top-left to bottom-right; drawVertices takes the same indices.
        assertEquals(listOf(0, 2, 3, 0, 3, 1), mochiMeshIndices(MeshSpec(1, 1)))
        val engine = MochiPhysicsEngine(1000, 800)
        val deformer = MochiMeshDeformer(engine)
        val mask = fullMask(deformer)
        engine.grab(0.5f, 0.5f, 0.5f, 0.5f)
        engine.drag(0.58f, 0.53f)
        repeat(60) { frame(engine, deformer, mask) }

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
        val deformer = MochiMeshDeformer(engine)
        val mask = fullMask(deformer)
        engine.addReleased(0.5f, 0.5f, 0.05f, 0f, 0f, 0f)
        deformer.update(mask)
        val valid = deformer.displacementUv.copyOf()
        engine.curX[0] = Float.NaN
        deformer.update(mask)
        assertContentEquals(valid, deformer.displacementUv) // the last valid mesh stays
    }
}

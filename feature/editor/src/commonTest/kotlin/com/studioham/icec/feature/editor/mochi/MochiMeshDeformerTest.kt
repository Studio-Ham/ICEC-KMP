package com.studioham.icec.feature.editor.mochi

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// docs/specs/mochi-elastic.md 4.4절 and the MochiMeshDeformerTest row of the test plan (AC-20, AC-21).
class MochiMeshDeformerTest {
    /** A 720 x 960 photo (mask 384 x 512), its regions, and the deformer of one mesh kind. */
    private class Rig(
        alongTheMove: Boolean,
        paint: MochiMaskBuffer.() -> Unit,
    ) {
        val physics = MochiPhysicsEngine(720, 960)
        val mask = MochiMaskBuffer(720, 960).apply { paint() }
        val regions = MochiRegions(mask)
        val deformer = MochiMeshDeformer(physics, regions, mask.width, mask.height, alongTheMove)
        private var now = 0L

        init {
            assertTrue(mask.flush())
            regions.sync()
        }

        fun frame() {
            now += 16_666_667L
            physics.step(now)
            deformer.update()
        }

        /** Grabs (u, v), moves the finger ([dx], [dy]) physics units away, and runs [frames] 60Hz frames. */
        fun pull(
            u: Float,
            v: Float,
            dx: Float,
            dy: Float,
            frames: Int = 60,
        ): Int {
            val id = regions.at(u, v)
            assertTrue(id >= 0 && mask.grabbable(u, v), "no region at $u, $v")
            assertTrue(physics.grab(u, v, u, v, PULL_LIMIT, id))
            physics.drag(u + dx / physics.scaleX, v + dy / physics.scaleY)
            repeat(frames) { frame() }
            return id
        }

        fun settle() {
            physics.release()
            var frames = 0
            while (physics.isActive && frames++ < 120) frame()
            assertTrue(!physics.isActive, "settled")
        }

        fun mesh(id: Int) = assertNotNull(deformer.meshOf(id), "region $id has no layer")

        /** The largest vertex move of region [id], physics units: the full spring move at the grab point and ahead. */
        fun move(id: Int): Float {
            val m = mesh(id)
            var largest = 0f
            for (k in 0 until m.spec.vertexCount) {
                largest =
                    max(
                        largest,
                        hypot(
                            (m.shown[2 * k] - m.base[2 * k]) * physics.scaleX,
                            (m.shown[2 * k + 1] - m.base[2 * k + 1]) * physics.scaleY,
                        ),
                    )
            }
            return largest
        }

        /** The drawn triangles of region [id] whose shown area is under [ratio] of the original, or turned over. */
        fun folds(
            id: Int,
            ratio: Float = 1e-3f,
        ): Int {
            val m = mesh(id)
            val idx = mochiMeshIndices(m.spec)
            var folds = 0
            for (t in idx.indices step 3) {
                val (i, j, k) = Triple(idx[t], idx[t + 1], idx[t + 2])
                val before = area(m.base, i, j, k)
                val after = area(m.shown, i, j, k)
                if (!(after / before >= ratio)) folds++
            }
            return folds
        }

        private fun area(
            p: FloatArray,
            i: Int,
            j: Int,
            k: Int,
        ) = (p[2 * j] - p[2 * i]) * (p[2 * k + 1] - p[2 * i + 1]) - (p[2 * j + 1] - p[2 * i + 1]) * (p[2 * k] - p[2 * i])
    }

    private fun MochiMaskBuffer.stroke(
        ratio: Float,
        vararg points: Pair<Float, Float>,
    ) {
        beginStroke(points[0].first, points[0].second, ratio, MaskBrushTool.Brush)
        for ((u, v) in points.drop(1)) strokeTo(u, v)
        endStroke()
    }

    // The cheeks of the experiment report: 95 px of 720 is 0.13 of the short side, 240 px apart.
    private val left = 240f / 720 to 585f / 960
    private val right = 480f / 720 to 585f / 960
    private val twoCheeks = { m: MochiMaskBuffer ->
        m.stroke(0.13f, left)
        m.stroke(0.13f, right)
    }
    private val joined = { m: MochiMaskBuffer ->
        twoCheeks(m)
        m.stroke(0.036f, left, right)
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

    /** AC-20: paint apart is two regions, paint that touches is one; the 0.05 blur edge decides. */
    @Test
    fun separatePaintIsTwoRegionsAndTouchingPaintIsOne() {
        for ((paint, count) in listOf(twoCheeks to 2, joined to 1)) {
            val rig = Rig(true, paint)
            assertEquals(count, rig.regions.count)
            val a = rig.regions.at(left.first, left.second)
            val b = rig.regions.at(right.first, right.second)
            assertTrue(a >= 0 && b >= 0)
            assertEquals(count == 1, a == b)
            assertEquals(-1, rig.regions.at(0.5f, 0.1f), "unpainted")
            assertTrue(rig.regions.alpha(a, left.first * rig.mask.width, left.second * rig.mask.height) > 0.9f)
            if (count == 2) assertEquals(0f, rig.regions.alpha(a, right.first * rig.mask.width, right.second * rig.mask.height))
        }
        // Painting again labels again.
        val rig = Rig(true, twoCheeks)
        rig.mask.stroke(0.036f, left, right)
        assertTrue(rig.mask.flush())
        assertTrue(rig.regions.sync())
        assertEquals(1, rig.regions.count)
        assertTrue(!rig.regions.sync(), "no change, no relabel")
    }

    /**
     * AC-20: the grabbed cheek alone gets a layer; while it rebounds the other cheek is pulled on its own, and the first
     * one's mesh is the same, bit for bit, as without the second pull. The joined band moves as one region.
     */
    @Test
    fun aReboundingRegionKeepsItsCourseWhileAnotherIsPulled() {
        val solo = Rig(true, twoCheeks)
        val both = Rig(true, twoCheeks)
        val a = solo.pull(left.first, left.second, -0.20f, 0.12f, frames = 27)
        assertEquals(a, both.pull(left.first, left.second, -0.20f, 0.12f, frames = 27))
        val b = both.regions.at(right.first, right.second)
        assertNull(both.deformer.meshOf(b), "the other cheek has no layer: it shows the original")
        solo.physics.release()
        both.physics.release()
        repeat(6) {
            solo.frame()
            both.frame()
        }
        val rebounding = both.physics.indexOf(a)
        assertTrue(hypot(both.physics.curX[rebounding], both.physics.curY[rebounding]) > 0.01f, "still rebounding")
        assertTrue(both.physics.grab(right.first, right.second, right.first, right.second, PULL_LIMIT, b))
        both.physics.drag(right.first + 0.22f, right.second - 0.14f / both.physics.scaleY)
        repeat(20) {
            solo.frame()
            both.frame()
            if (solo.physics.indexOf(a) >= 0) assertContentEquals(solo.mesh(a).shown, both.mesh(a).shown)
        }
        assertTrue(both.move(b) > 0.2f, "the second cheek follows its finger: ${both.move(b)}")
        assertEquals(0, both.folds(b))
        both.settle()
        assertNull(both.deformer.meshOf(a))
        assertNull(both.deformer.meshOf(b), "at rest every layer is gone: the original alone")

        val band = Rig(true, joined)
        val id = band.pull(left.first, left.second, 0.1f, 0f)
        assertEquals(id, band.regions.at(right.first, right.second))
        assertEquals(1, band.physics.count)
    }

    /**
     * AC-21 and the slider removal: the layer follows the finger from the render mesh, short and long, with no area guard
     * cap (build 9 high stopped near 0.108 here). Nothing folds; the rear tail stays; the settled photo has no layer.
     */
    @Test
    fun theFrontLayerStretchesShortAndLongPullsWithoutFolding() {
        val cases =
            listOf(
                Triple(twoCheeks, left, -0.07f to 0.07f),
                Triple(twoCheeks, left, 0.40f to 0.40f),
                Triple(twoCheeks, right, 0.22f to -0.14f),
                Triple(joined, left, -0.20f to 0.12f),
                Triple(joined, right, 0.25f to 0f),
            )
        val ratios = mutableListOf<Float>()
        for ((paint, at, finger) in cases) {
            val rig = Rig(true, paint)
            val id = rig.pull(at.first, at.second, finger.first, finger.second)
            val move = rig.move(id)
            ratios += move / hypot(finger.first, finger.second)
            assertEquals(0, rig.folds(id), "folds at $at $finger")
            val m = rig.mesh(id)
            for (k in 0 until m.spec.vertexCount) {
                val still = m.shown[2 * k] == m.base[2 * k] && m.shown[2 * k + 1] == m.base[2 * k + 1]
                if (m.integral[k] <= 1.5f) assertTrue(still, "rear $k moved")
            }
            rig.settle()
            assertNull(rig.deformer.meshOf(id))
        }
        println("Front layer move / finger: ${ratios.joinToString()}")
        assertTrue(ratios[0] >= 0.97f, "short pull ${ratios[0]}")
        assertTrue(ratios[1] >= 0.80f && ratios[1] * hypot(0.4f, 0.4f) > 0.3f, "long diagonal ${ratios[1]}")
    }

    /** AC-21: the region where it was stays covered by the stretched photo (back fill), so a concave band shows no double. */
    @Test
    fun theRestingRegionStaysUnderTheStretchedPhoto() {
        val rig = Rig(true, joined)
        val id = rig.pull(left.first, left.second, -0.20f, 0.12f)
        var inside = 0
        var bare = 0
        for (y in 0 until rig.mask.height step 2) {
            for (x in 0 until rig.mask.width step 2) {
                if (rig.regions.alpha(id, x + 0.5f, y + 0.5f) < 0.9f) continue
                inside++
                if (rig.deformer.toOriginal(id, (x + 0.5f) / rig.mask.width, (y + 0.5f) / rig.mask.height) == null) bare++
            }
        }
        assertTrue(inside > 1000)
        assertEquals(0, bare, "original pixels of the band no layer covers")
    }

    /** Spec 5절 직각 테두리: a region on the photo edge pulled inward keeps its rear on the edge. */
    @Test
    fun aRegionOnThePhotoEdgeKeepsItsRearThere() {
        val rig = Rig(true) { stroke(0.16f, 700f / 720 to 600f / 960) }
        val id = rig.pull(700f / 720, 600f / 960, -0.25f, 0.03f)
        val m = rig.mesh(id)
        var edge = 0
        for (k in 0 until m.spec.vertexCount) {
            if (m.base[2 * k] < 1f) continue
            edge++
            assertEquals(m.base[2 * k], m.shown[2 * k], "vertex $k past the right edge moved")
        }
        assertTrue(edge > 0)
        assertEquals(0, rig.folds(id))
    }

    @Test
    fun toOriginalInvertsTheShownMesh() {
        for (along in listOf(true, false)) {
            val rig = Rig(along, twoCheeks)
            val id = rig.pull(left.first, left.second, 0.12f, 0.05f)
            val m = rig.mesh(id)
            for (k in 0 until m.spec.vertexCount step 7) {
                val original = assertNotNull(rig.deformer.toOriginal(id, m.shown[2 * k], m.shown[2 * k + 1]))
                assertEquals(m.base[2 * k], original.x, 1e-4f, "vertex $k, along $along")
                assertEquals(m.base[2 * k + 1], original.y, 1e-4f, "vertex $k, along $along")
            }
            assertNull(rig.deformer.toOriginal(id + 1, 0.5f, 0.5f), "a resting region has no layer")
        }
    }

    @Test
    fun theTrianglesAreCutLikeDrawBitmapMesh() {
        // AOSP SkiaCanvas::drawBitmapMesh cuts each cell from top-left to bottom-right; drawVertices takes the same indices.
        assertEquals(listOf(0, 2, 3, 0, 3, 1), mochiMeshIndices(MeshSpec(1, 1)))
    }

    /** AC-06: a still regrab of the stretched tip during the rebound holds the same region and moves nothing 1px. */
    @Test
    fun aStillRegrabOfTheTipHoldsTheRegionAndDoesNotJump() {
        val rig = Rig(true, twoCheeks)
        val id = rig.pull(left.first, left.second, 0.15f, 0f, frames = 6)
        rig.physics.release()
        repeat(2) { rig.frame() }
        val m = rig.mesh(id)
        val n = m.spec.cols
        val tip = (n / 2) * (n + 1) + n / 2 + 3 // ahead of the grab point: on the full move
        val fingerU = m.shown[2 * tip]
        val fingerV = m.shown[2 * tip + 1]
        val origin = assertNotNull(rig.deformer.toOriginal(id, fingerU, fingerV))
        assertEquals(id, rig.regions.at(origin.x, origin.y))
        val before = m.shown.copyOf()
        assertTrue(rig.physics.grab(origin.x, origin.y, fingerU, fingerV, PULL_LIMIT, id))
        assertEquals(1, rig.physics.count, "the same spring")
        rig.frame()
        var jump = 0f
        for (k in 0 until m.spec.vertexCount) {
            jump =
                max(jump, hypot(m.shown[2 * k] - before[2 * k], m.shown[2 * k + 1] - before[2 * k + 1]))
        }
        assertTrue(jump * 720 <= 1f, "the regrab moved a vertex ${jump * 720} px")
    }

    /**
     * Android API 24–28 fallback: the fixed photo grid keeps regions apart and every triangle at 15%; an axis pull
     * follows like the front layer, a diagonal one keeps the main axis and gives up part of the cross axis.
     */
    @Test
    fun thePhotoGridFallbackKeepsRegionsApartWithoutFolding() {
        val axis = Rig(false, twoCheeks)
        val a = axis.pull(left.first, left.second, -0.15f, 0f)
        assertNull(axis.deformer.meshOf(axis.regions.at(right.first, right.second)))
        assertEquals(0, axis.folds(a, 0.15f - 1e-4f))
        val axisRatio = axis.move(a) / 0.15f
        assertTrue(axisRatio >= 0.97f, "axis $axisRatio")
        axis.settle()
        assertNull(axis.deformer.meshOf(a))

        val diagonal = Rig(false, twoCheeks)
        val d = diagonal.pull(left.first, left.second, 0.40f, 0.40f)
        assertEquals(0, diagonal.folds(d, 0.15f - 1e-4f))
        val m = diagonal.mesh(d)
        var along = 0f
        var across = 0f
        for (k in 0 until m.spec.vertexCount) {
            val du = (m.shown[2 * k] - m.base[2 * k]) * diagonal.physics.scaleX
            val dv = (m.shown[2 * k + 1] - m.base[2 * k + 1]) * diagonal.physics.scaleY
            along = max(along, max(abs(du), abs(dv)))
            across = max(across, min(abs(du), abs(dv)))
        }
        val i = diagonal.physics.indexOf(d)
        println(
            "Photo grid: axis $axisRatio, diagonal main $along cross $across of ${diagonal.physics.curX[i]}, ${diagonal.physics.curY[i]}",
        )
        assertEquals(max(abs(diagonal.physics.curX[i]), abs(diagonal.physics.curY[i])), along, 1e-4f)
        assertTrue(across < along, "the cross axis gives way: $across of $along")
    }
}

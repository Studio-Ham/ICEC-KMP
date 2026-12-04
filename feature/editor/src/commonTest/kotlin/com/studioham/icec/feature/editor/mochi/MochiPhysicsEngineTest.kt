package com.studioham.icec.feature.editor.mochi

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// docs/specs/mochi-elastic.md 4.3절 and the MochiPhysicsEngineTest row of the test plan.
class MochiPhysicsEngineTest {
    private var now = 0L

    private fun MochiPhysicsEngine.frame(nanos: Long = 16_666_667L) {
        now += nanos
        step(now)
    }

    /** Steps 60Hz frames until the engine rests; returns the seconds it took. */
    private fun MochiPhysicsEngine.settle(): Float {
        var frames = 0
        while (isActive && frames < 600) {
            frame()
            frames++
        }
        assertFalse(isActive, "still active after 10s")
        return frames / 60f
    }

    /** The spec pull: 15% of the short side to the right, held for about 0.1s (6 frames of 60Hz). */
    private fun MochiPhysicsEngine.normalPull() {
        assertTrue(grab(0.5f, 0.5f, 0.5f, 0.5f))
        drag(0.65f, 0.5f)
        repeat(6) { frame() }
    }

    @Test
    fun aDragMovesTheSpringInTheFirstFrame() {
        val engine = MochiPhysicsEngine(1000, 1000)
        assertTrue(engine.grab(0.5f, 0.5f, 0.5f, 0.5f))
        engine.drag(0.6f, 0.5f)
        engine.frame()
        assertTrue(engine.curX[0] > 0f, "first frame cur ${engine.curX[0]}")
    }

    @Test
    fun releaseKeepsTheVelocityOvershootsAndSettlesWithin500ms() {
        val engine = MochiPhysicsEngine(1000, 1000)
        engine.normalPull()
        val cur = engine.curX[0]
        val vel = engine.velX[0]
        assertTrue(cur > 0.06f && cur < MAX_DELTA, "pulled cur $cur")
        engine.release()
        assertEquals(cur, engine.curX[0])
        assertEquals(vel, engine.velX[0])
        var least = cur
        var seconds = 0f
        while (engine.isActive) {
            engine.frame()
            seconds += 1 / 60f
            if (engine.count > 0) least = minOf(least, engine.curX[0])
        }
        assertTrue(least < 0f, "the rebound passes the original ($least)")
        // Build 10 (ζ 0.22): first peak 48.5% of the released displacement, at rest after 0.47s.
        assertTrue(-least / cur in 0.30f..0.42f, "first peak ${-least / cur} of the release")
        assertTrue(seconds <= 0.4f, "settled after ${seconds}s")
        assertEquals(0, engine.count)
        assertEquals(-1, engine.dragIndex)
    }

    /** A spring moves its whole region, so a grab anywhere in the region holds its live spring. */
    @Test
    fun aStillRegrabAnywhereKeepsTheDisplacement() {
        for (offset in listOf(0f, 0.09f, 0.4f)) {
            val engine = MochiPhysicsEngine(1000, 1000)
            engine.normalPull()
            engine.release()
            repeat(4) { engine.frame() } // about the first rebound peak
            val before = engine.curX[0] to engine.curY[0]
            assertTrue(abs(before.first) > 0.01f)
            assertTrue(engine.grab(0.5f + offset, 0.5f, 0.3f, 0.3f), "regrab at +$offset")
            assertEquals(0.5f, engine.originU[0], "the first grab point stays the origin")
            assertEquals(1, engine.count) // the same spring, not a new one
            assertEquals(0f, engine.velX[0])
            engine.frame()
            assertTrue(abs(engine.curX[0] - before.first) <= 1e-5f, "jump ${engine.curX[0] - before.first} at +$offset")
            assertTrue(abs(engine.curY[0] - before.second) <= 1e-5f)
        }
    }

    @Test
    fun aRegrabOverTheSoftCapKeepsItThenFollowsTheFinger() {
        val engine = MochiPhysicsEngine(1000, 1000)
        engine.addReleased(0.5f, 0.5f, 0.1f, 0f, 0f, 0f)
        assertTrue(engine.grab(0.5f, 0.5f, 0.5f, 0.5f))
        engine.frame()
        assertTrue(abs(engine.curX[0] - 0.1f) <= 1e-5f, "still regrab over L moved to ${engine.curX[0]}")
        // A move of r or more drops the part over the cap: the target is softClamp(rawBase + d).
        engine.drag(0.5f, 0.5f + SPRING_RADIUS)
        repeat(60) { engine.frame() }
        val c = 0.999f * MAX_DELTA
        val rawBase = c / kotlin.math.sqrt(1f - c * c / (MAX_DELTA * MAX_DELTA))
        val k = 1f / hypot(1f, hypot(rawBase, SPRING_RADIUS) / MAX_DELTA)
        assertEquals(rawBase * k, engine.curX[0], 1e-4f)
        assertEquals(SPRING_RADIUS * k, engine.curY[0], 1e-4f)
    }

    /** Spec 자리 넘김 검증, 주입 테스트: a pulse at the cap replaces the smallest shown displacement, though its speed is the highest. */
    @Test
    fun theCapTakesTheReleasedSpringShownTheLeast() {
        val engine = MochiPhysicsEngine(1000, 1000)
        val points = listOf(0.25f, 0.5f, 0.75f).flatMap { v -> listOf(0.25f, 0.5f, 0.75f).map { u -> u to v } }
        points.take(8).forEachIndexed { i, (u, v) ->
            when (i) {
                0 -> engine.addReleased(u, v, 0.01f, 0f, 0f, 0f, region = i)
                1 -> engine.addReleased(u, v, 0.001f, 0f, 1f, 0f, region = i)
                else -> engine.addReleased(u, v, 0.02f, 0f, 0f, 0f, region = i)
            }
        }
        val (u9, v9) = points[8]
        engine.pulse(u9, v9, region = 8)
        assertEquals(MAX_SPRINGS, engine.count)
        assertEquals(u9, engine.originU[1], "the second spring's slot")
        assertEquals(0f, engine.velX[1])
        assertEquals(0.01f, engine.curX[0])
        for (i in 2 until 8) assertEquals(0.02f, engine.curX[i])

        // At the cap a grab holds the spring of its region.
        assertTrue(engine.grab(points[3].first + 0.05f, points[3].second, 0f, 0f, region = 3))
        assertEquals(3, engine.dragIndex)
        assertEquals(MAX_SPRINGS, engine.count)

        // A pulse during the drag never takes the dragged slot.
        engine.pulse(0.1f, 0.9f, region = 9)
        assertEquals(MAX_SPRINGS, engine.count)
        assertEquals(3, engine.dragIndex)
        assertEquals(0.02f, engine.curX[3])
    }

    @Test
    fun aTieTakesTheOldestSpring() {
        val engine = MochiPhysicsEngine(1000, 1000)
        for (i in 0 until 8) engine.addReleased(0.1f + 0.1f * i, 0.5f, 0.02f, 0f, 0f, 0f, region = i)
        engine.pulse(0.5f, 0.9f, region = 8)
        assertEquals(0.9f, engine.originV[0], "the oldest slot")
        for (i in 1 until 8) assertEquals(0.5f, engine.originV[i])
        assertEquals(MAX_SPRINGS, engine.count)
    }

    @Test
    fun pulseAddsAReleasedSpringAtTheSoftClampedPull() {
        val engine = MochiPhysicsEngine(1000, 1000)
        engine.pulse(0.5f, 0.5f)
        assertEquals(1, engine.count)
        assertEquals(-1, engine.dragIndex)
        assertEquals(0f, engine.curX[0])
        assertEquals(-0.0648f, engine.curY[0], 1e-3f)
        assertTrue(engine.settle() <= 0.5f)
    }

    /** P6-A D3: a Reduce Motion release or switch ends the motion outside step(); the next first frame is 1/60s. */
    @Test
    fun theFirstFrameAfterAReduceMotionRestIsANominal60HzFrame() {
        fun MochiPhysicsEngine.firstFrameCur(): Float {
            assertTrue(grab(0.5f, 0.5f, 0.5f, 0.5f))
            drag(0.6f, 0.5f)
            frame()
            return curX[dragIndex]
        }
        val expected = MochiPhysicsEngine(1000, 1000).apply { reduceMotion = true }.firstFrameCur()

        // A release under Reduce Motion removes the spring at once.
        val released = MochiPhysicsEngine(1000, 1000).apply { reduceMotion = true }
        released.firstFrameCur()
        repeat(3) { released.frame() }
        released.release()
        assertFalse(released.isActive)
        now += 1_000_000_000L // idle
        assertEquals(expected, released.firstFrameCur())

        // Switching Reduce Motion on removes the released springs at once.
        val switched = MochiPhysicsEngine(1000, 1000)
        switched.normalPull()
        switched.release()
        switched.frame()
        switched.reduceMotion = true
        assertFalse(switched.isActive)
        now += 1_000_000_000L
        assertEquals(expected, switched.firstFrameCur())
    }

    @Test
    fun reduceMotionDropsReleasedSpringsAndReturnsInTheSameFrame() {
        val engine = MochiPhysicsEngine(1000, 1000)
        assertTrue(engine.grab(0.1f, 0.1f, 0.1f, 0.1f))
        engine.drag(0.2f, 0.1f)
        engine.pulse(0.5f, 0.5f, region = 1)
        engine.frame()
        assertEquals(2, engine.count)
        engine.reduceMotion = true
        assertEquals(1, engine.count, "only the dragged spring stays")
        assertEquals(0, engine.dragIndex)
        engine.frame()
        assertTrue(engine.curX[0] > 0f, "the drag still follows the finger")
        engine.release()
        assertEquals(0, engine.count)
        assertFalse(engine.isActive)
        engine.pulse(0.5f, 0.5f)
        assertEquals(0, engine.count, "no spring for the accessibility pull")
    }

    @Test
    fun clearDropsEverythingAtOnce() {
        val engine = MochiPhysicsEngine(1000, 1000)
        engine.normalPull()
        engine.pulse(0.2f, 0.2f, region = 1)
        engine.clear()
        assertEquals(0, engine.count)
        assertEquals(-1, engine.dragIndex)
        assertFalse(engine.isActive)
    }

    @Test
    fun aLongFrameGapIsCappedAtAThirtiethOfASecond() {
        fun afterGap(gapNanos: Long): Float {
            val engine = MochiPhysicsEngine(1000, 1000)
            now = 0L
            engine.grab(0.5f, 0.5f, 0.5f, 0.5f)
            engine.drag(0.6f, 0.5f)
            engine.frame()
            engine.frame(gapNanos)
            return engine.curX[0]
        }
        assertEquals(afterGap(100_000_000L), afterGap(1_000_000_000L))
    }

    @Test
    fun nonFiniteInputChangesNothing() {
        val engine = MochiPhysicsEngine(1000, 1000)
        assertFalse(engine.grab(Float.NaN, 0.5f, 0.5f, 0.5f))
        assertFalse(engine.grab(0.5f, 0.5f, Float.POSITIVE_INFINITY, 0.5f))
        engine.pulse(Float.NaN, 0.5f)
        assertEquals(0, engine.count)
        assertTrue(engine.grab(0.5f, 0.5f, 0.5f, 0.5f))
        engine.drag(0.6f, 0.5f)
        engine.drag(Float.NaN, Float.NEGATIVE_INFINITY)
        engine.frame()
        assertTrue(engine.curX[0] > 0f && engine.curX[0].isFinite())
        assertFalse(engine.grab(0.2f, 0.2f, 0.2f, 0.2f), "one drag at a time")
    }

    /**
     * AC-20: one spring per region. A pulse restarts its region's released spring and leaves a held one alone; a grab
     * of another region during a rebound adds its own spring, and the rebound keeps its course.
     */
    @Test
    fun eachRegionHasItsOwnSpring() {
        val solo = MochiPhysicsEngine(1000, 1000)
        val both = MochiPhysicsEngine(1000, 1000)
        var t = 0L
        val step = {
            t += 16_666_667L
            solo.step(t)
            both.step(t)
        }
        for (e in listOf(solo, both)) {
            assertTrue(e.grab(0.5f, 0.5f, 0.5f, 0.5f))
            e.drag(0.65f, 0.5f)
        }
        repeat(6) { step() }
        solo.release()
        both.release()
        repeat(3) { step() }
        assertTrue(both.grab(0.2f, 0.2f, 0.2f, 0.2f, region = 1))
        both.drag(0.3f, 0.2f)
        assertEquals(2, both.count)
        repeat(10) {
            step()
            val i = both.indexOf(0)
            if (i >= 0) assertEquals(solo.curX[0], both.curX[i], "the rebound keeps its course")
        }
        val held = both.indexOf(1)
        val before = both.curX[held]
        both.pulse(0.2f, 0.2f, region = 1)
        assertEquals(held, both.dragIndex, "a pulse leaves the held spring alone")
        assertEquals(before, both.curX[held])
        both.release()
        both.pulse(0.2f, 0.2f, region = 1)
        val i = both.indexOf(1)
        assertEquals(0f, both.velX[i])
        assertTrue(both.curY[i] < 0f, "restarted at the accessibility pull")
    }

    /** A face result relabels: springs follow their origin; two in one region keep the dragged one. */
    @Test
    fun aRelabelKeepsTheDraggedSpringOfAMergedRegion() {
        val engine = MochiPhysicsEngine(1000, 1000)
        engine.addReleased(0.2f, 0.5f, 0.02f, 0f, 0f, 0f, region = 0)
        assertTrue(engine.grab(0.8f, 0.5f, 0.8f, 0.5f, region = 1))
        engine.addReleased(0.5f, 0.1f, 0.02f, 0f, 0f, 0f, region = 2)
        engine.retarget { u, v -> if (v > 0.3f) 5 else -1 }
        assertEquals(1, engine.count)
        assertEquals(5, engine.region[engine.dragIndex])
        assertEquals(0.8f, engine.originU[engine.dragIndex])
    }

    /** A grab or pulse needs a cap above 0 and finite; otherwise nothing changes. */
    @Test
    fun aGrabAndAPulseNeedAPositiveFiniteCap() {
        val engine = MochiPhysicsEngine(1000, 1000)
        for (limit in listOf(0f, -0.1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertFalse(engine.grab(0.5f, 0.5f, 0.5f, 0.5f, limit))
            engine.pulse(0.5f, 0.5f, limit)
        }
        assertEquals(0, engine.count)
        assertEquals(-1, engine.dragIndex)
    }

    /** Spec 8절: two fingers hold two regions at once; each release lets go of its own region only, in either order. */
    @Test
    fun twoFingersHoldTwoRegionsAndReleaseInAnyOrder() {
        for (firstOut in listOf(1L, 2L)) {
            val engine = MochiPhysicsEngine(1000, 1000)
            assertTrue(engine.grab(0.3f, 0.5f, 0.3f, 0.5f, region = 0, pointer = 1L))
            assertTrue(engine.grab(0.7f, 0.5f, 0.7f, 0.5f, region = 1, pointer = 2L))
            assertTrue(engine.holds(1L) && engine.holds(2L))
            engine.drag(0.4f, 0.5f, pointer = 1L)
            engine.drag(0.7f, 0.6f, pointer = 2L)
            repeat(6) { engine.frame() }
            val a = engine.indexOf(0)
            val b = engine.indexOf(1)
            assertTrue(engine.curX[a] > 0.04f && abs(engine.curY[a]) < 1e-4f, "finger 1 moves region 0 only along x")
            assertTrue(engine.curY[b] > 0.04f && abs(engine.curX[b]) < 1e-4f, "finger 2 moves region 1 only along y")
            assertFalse(engine.release(3L), "an unknown finger releases nothing")
            assertTrue(engine.release(firstOut))
            assertFalse(engine.release(firstOut), "a second release of the same finger does nothing")
            val stillHeld = 3L - firstOut
            val heldRegion = if (stillHeld == 1L) 0 else 1
            assertTrue(engine.holds(stillHeld))
            engine.drag(if (stillHeld == 1L) 0.45f else 0.7f, if (stillHeld == 1L) 0.5f else 0.65f, pointer = stillHeld)
            repeat(60) { engine.frame() }
            assertEquals(1, engine.count, "the released region rested; the held one stays")
            assertEquals(heldRegion, engine.region[0])
            assertEquals(0, engine.dragIndex)
            assertTrue(engine.release(stillHeld))
            engine.settle()
        }
    }

    /** No duplicate ownership: a held region refuses another finger, and a finger holds one region at most. */
    @Test
    fun aHeldRegionAndAHoldingFingerRefuseASecondGrab() {
        val engine = MochiPhysicsEngine(1000, 1000)
        assertTrue(engine.grab(0.3f, 0.5f, 0.3f, 0.5f, region = 0, pointer = 1L))
        assertFalse(engine.grab(0.35f, 0.5f, 0.35f, 0.5f, region = 0, pointer = 2L), "same region, other finger")
        assertFalse(engine.grab(0.7f, 0.5f, 0.7f, 0.5f, region = 1, pointer = 1L), "same finger, other region")
        assertEquals(1, engine.count)
        assertFalse(engine.holds(2L))
        // Released, the region regrabs with any finger.
        engine.release(1L)
        engine.frame()
        assertTrue(engine.grab(0.35f, 0.5f, 0.35f, 0.5f, region = 0, pointer = 2L))
        assertEquals(1, engine.count)
    }

    /** A cancelled stream lets go of every finger; Reduce Motion drops only the released finger's spring. */
    @Test
    fun releaseAllAndReduceMotionKeepTheOtherFinger() {
        val engine = MochiPhysicsEngine(1000, 1000)
        assertTrue(engine.grab(0.3f, 0.5f, 0.3f, 0.5f, region = 0, pointer = 1L))
        assertTrue(engine.grab(0.7f, 0.5f, 0.7f, 0.5f, region = 1, pointer = 2L))
        engine.drag(0.4f, 0.5f, pointer = 1L)
        engine.drag(0.8f, 0.5f, pointer = 2L)
        repeat(6) { engine.frame() }
        engine.reduceMotion = true
        assertEquals(2, engine.count, "held springs keep tracking")
        engine.release(2L)
        assertEquals(1, engine.count)
        assertEquals(0, engine.region[0])
        assertTrue(engine.holds(1L))
        assertTrue(engine.releaseAll())
        assertFalse(engine.isActive)
        assertFalse(engine.releaseAll())
        engine.reduceMotion = false
        assertTrue(engine.grab(0.3f, 0.5f, 0.3f, 0.5f, region = 0, pointer = 1L))
        assertTrue(engine.grab(0.7f, 0.5f, 0.7f, 0.5f, region = 1, pointer = 2L))
        assertTrue(engine.releaseAll())
        assertFalse(engine.isDragging)
        assertEquals(2, engine.count, "both rebound")
    }

    /** Fingers on every slot: a ninth region does not grab and takes no held slot. */
    @Test
    fun heldSpringsAreNeverTakenOver() {
        val engine = MochiPhysicsEngine(1000, 1000)
        for (k in 0 until MAX_SPRINGS) assertTrue(engine.grab(0.1f * k, 0.5f, 0.1f * k, 0.5f, region = k, pointer = k.toLong()))
        assertFalse(engine.grab(0.95f, 0.5f, 0.95f, 0.5f, region = MAX_SPRINGS, pointer = 99L))
        engine.pulse(0.95f, 0.5f, region = MAX_SPRINGS)
        assertEquals(MAX_SPRINGS, engine.count)
        assertEquals(-1, engine.indexOf(MAX_SPRINGS))
    }

    /** Two held regions merged by a relabel: the latest grab keeps its finger, the other goes with its finger. */
    @Test
    fun aRelabelMergingTwoHeldSpringsKeepsTheLatest() {
        val engine = MochiPhysicsEngine(1000, 1000)
        assertTrue(engine.grab(0.3f, 0.5f, 0.3f, 0.5f, region = 0, pointer = 1L))
        assertTrue(engine.grab(0.7f, 0.5f, 0.7f, 0.5f, region = 1, pointer = 2L))
        engine.retarget { _, _ -> 4 }
        assertEquals(1, engine.count)
        assertTrue(engine.holds(2L))
        assertFalse(engine.holds(1L))
        assertFalse(engine.release(1L))
    }
}

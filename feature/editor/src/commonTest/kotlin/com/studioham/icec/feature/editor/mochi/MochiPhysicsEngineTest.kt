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
        assertTrue(engine.ramp[0] > 0f && engine.ramp[0] < 1f, "ramp ${engine.ramp[0]}")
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
        assertTrue(seconds <= 0.5f, "settled after ${seconds}s")
        assertEquals(0, engine.count)
        assertEquals(-1, engine.dragIndex)
    }

    @Test
    fun aStillRegrabOnTheSamePointOrANeighbourKeepsTheDisplacement() {
        for (offset in listOf(0f, 0.09f)) {
            val engine = MochiPhysicsEngine(1000, 1000)
            engine.normalPull()
            engine.release()
            repeat(4) { engine.frame() } // about the first rebound peak
            val before = engine.curX[0] to engine.curY[0]
            assertTrue(abs(before.first) > 0.01f)
            assertTrue(engine.grab(0.5f + offset, 0.5f, 0.3f, 0.3f), "regrab at +$offset")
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

    @Test
    fun aFarGrabAddsASpringAndTheOthersKeepRebounding() {
        val engine = MochiPhysicsEngine(1000, 1000)
        engine.normalPull()
        engine.release()
        engine.frame()
        assertTrue(engine.grab(0.2f, 0.2f, 0.2f, 0.2f))
        assertEquals(2, engine.count)
        assertEquals(1, engine.dragIndex)
        assertEquals(0f, engine.ramp[1])
        val first = engine.curX[0]
        engine.frame()
        assertTrue(engine.curX[0] != first, "the released spring keeps moving")
    }

    /** Spec 자리 넘김 검증, 주입 테스트: the smallest shown displacement goes, though its speed is the highest. */
    @Test
    fun theCapTakesTheReleasedSpringShownTheLeast() {
        val engine = MochiPhysicsEngine(1000, 1000)
        val points = listOf(0.25f, 0.5f, 0.75f).flatMap { v -> listOf(0.25f, 0.5f, 0.75f).map { u -> u to v } }
        points.take(8).forEachIndexed { i, (u, v) ->
            when (i) {
                0 -> engine.addReleased(u, v, 0.01f, 0f, 0f, 0f)
                1 -> engine.addReleased(u, v, 0.001f, 0f, 1f, 0f)
                else -> engine.addReleased(u, v, 0.02f, 0f, 0f, 0f)
            }
        }
        val (u9, v9) = points[8]
        assertTrue(engine.grab(u9, v9, u9, v9))
        assertEquals(MAX_SPRINGS, engine.count)
        assertEquals(1, engine.dragIndex, "the second spring's slot")
        assertEquals(u9, engine.originU[1])
        assertEquals(0f, engine.velX[1])
        assertEquals(0.01f, engine.curX[0])
        for (i in 2 until 8) assertEquals(0.02f, engine.curX[i])

        // At the cap a near grab holds the existing spring.
        engine.release()
        assertTrue(engine.grab(points[3].first + 0.05f, points[3].second, 0f, 0f))
        assertEquals(3, engine.dragIndex)
        assertEquals(MAX_SPRINGS, engine.count)

        // A pulse during the drag never takes the dragged slot.
        engine.pulse(0.1f, 0.9f)
        assertEquals(MAX_SPRINGS, engine.count)
        assertEquals(3, engine.dragIndex)
        assertEquals(0.02f, engine.curX[3])
    }

    @Test
    fun aTieTakesTheOldestSpring() {
        val engine = MochiPhysicsEngine(1000, 1000)
        for (i in 0 until 8) engine.addReleased(0.1f + 0.1f * i, 0.5f, 0.02f, 0f, 0f, 0f)
        engine.pulse(0.5f, 0.9f)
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
        assertEquals(1f, engine.ramp[0])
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
        engine.normalPull()
        engine.release()
        assertTrue(engine.grab(0.1f, 0.1f, 0.1f, 0.1f))
        engine.drag(0.2f, 0.1f)
        engine.frame()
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
        engine.pulse(0.2f, 0.2f)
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
}

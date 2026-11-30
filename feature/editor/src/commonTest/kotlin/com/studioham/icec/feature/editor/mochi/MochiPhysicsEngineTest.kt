package com.studioham.icec.feature.editor.mochi

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MochiPhysicsEngineTest {
    private var now = 0L

    /** Steps 60Hz frames for [seconds] or until the engine rests; returns the frames it ran. */
    private fun MochiPhysicsEngine.run(seconds: Float): Int {
        var frames = 0
        while (frames < seconds * 60) {
            now += 16_666_667L
            frames++
            if (!step(now)) break
        }
        return frames
    }

    private fun MochiPhysicsEngine.pin(
        u: Float,
        v: Float,
        du: Float,
        dv: Float,
    ) {
        assertTrue(grab(u, v, u, v), "grab $u, $v")
        drag(u + du, v + dv)
        assertTrue(release())
        run(2f)
    }

    @Test
    fun eightPinsStayAndTheNinthNewPlaceIsRefused() {
        val engine = MochiPhysicsEngine(1000, 1000)
        for (i in 0 until 8) engine.pin(0.2f + 0.2f * (i % 4), if (i < 4) 0.3f else 0.7f, 0.05f, 0f)
        assertEquals(8, engine.pinCount)
        val before = engine.pins()

        assertFalse(engine.grab(0.5f, 0.5f, 0.5f, 0.5f))

        assertEquals(before, engine.pins())
        assertEquals(-1, engine.dragIndex)
        assertFalse(engine.isActive)
        // A regrab still works at the cap.
        assertTrue(engine.grab(0.21f, 0.3f, 0.26f, 0.3f))
        assertEquals(8, engine.pinCount)
    }

    @Test
    fun grabInsideHalfTheRadiusRegrabsTheNearestPin() {
        val engine = MochiPhysicsEngine(1000, 1000) // radius 0.20: regrab within 0.10
        engine.pin(0.5f, 0.5f, 0.05f, 0f)
        engine.pin(0.3f, 0.5f, 0f, 0.04f)
        val other = engine.pins()[1]

        // 0.09 from the first pin, 0.11 from the second: the first.
        assertTrue(engine.grab(0.41f, 0.5f, 0.6f, 0.5f))
        assertEquals(0, engine.dragIndex)
        engine.drag(0.62f, 0.53f)
        assertTrue(engine.release())

        assertEquals(2, engine.pinCount)
        val pin = engine.pins()[0]
        assertEquals(0.5f, pin.originU)
        assertEquals(0.05f + 0.02f, pin.rawDeltaX, 1e-6f)
        assertEquals(0.03f, pin.rawDeltaY, 1e-6f)
        assertEquals(other, engine.pins()[1])

        // Over 0.10 from both: a new pin.
        engine.pin(0.4f, 0.5f + 0.11f, 0f, 0.02f)
        assertEquals(3, engine.pinCount)
    }

    @Test
    fun regrabDistanceIsMeasuredInPhysicsSpace() {
        val wide = MochiPhysicsEngine(2000, 1000) // u spans 2 short sides
        wide.pin(0.5f, 0.5f, 0.02f, 0f)
        wide.pin(0.56f, 0.5f, 0.02f, 0f) // 0.12 away in physics space
        assertEquals(2, wide.pinCount)

        val square = MochiPhysicsEngine(1000, 1000)
        square.pin(0.5f, 0.5f, 0.02f, 0f)
        square.pin(0.56f, 0.5f, 0.02f, 0f) // 0.06 away: a regrab
        assertEquals(1, square.pinCount)
    }

    @Test
    fun targetsFollowTheParamsFromTheKeptRawDelta() {
        val engine = MochiPhysicsEngine(1000, 1000)
        engine.pin(0.5f, 0.5f, 0.3f, 0f)
        val l = 0.20f * (0.20f + (0.65f - 0.20f) * 0.5f) // r * lerp(0.20, 0.65, p) = 0.085
        assertEquals(l, engine.maxDelta, 1e-6f)
        val raw = engine.rawX[0]
        val target = engine.targetX(0)
        assertEquals(raw / hypot(1f, raw / l), target, 1e-7f)
        assertEquals(target, engine.curX[0])

        engine.params = MochiParams(intensity = 0f, radiusRatio = 0.12f)
        assertTrue(engine.targetX(0) < target / 2)
        assertEquals(engine.targetX(0), engine.curX[0], "applies at once")
        assertEquals(raw, engine.rawX[0])

        engine.params = MochiParams()
        assertEquals(target, engine.targetX(0))
        assertEquals(target, engine.curX[0])
        assertFalse(engine.isActive)
    }

    @Test
    fun releaseSettlesOnTheTargetWithTheIntensitySpring() {
        // f = lerp(2.5, 3.5, p) Hz, ζ = lerp(0.85, 0.65, p); the default p = 0.5 is f = 3.0Hz, ζ = 0.75.
        for (p in listOf(0f, 0.5f, 1f)) {
            val engine = MochiPhysicsEngine(1000, 1000)
            engine.params = MochiParams(intensity = p)
            engine.grab(0.5f, 0.5f, 0.5f, 0.5f)
            engine.drag(1f, 0.5f)
            assertTrue(engine.release()) // A step from 0 to a target near L.
            val target = engine.targetX(0)
            val zeta = 0.85f - 0.20f * p
            val omega = 2f * PI.toFloat() * (2.5f + p)
            val damped = omega * sqrt(1f - zeta * zeta)

            // The analytic step response of that spring.
            fun response(t: Float) = 1f - exp(-zeta * omega * t) * (cos(damped * t) + zeta / sqrt(1f - zeta * zeta) * sin(damped * t))

            var peak = 0f
            var time = 0f
            val samples = mutableListOf(0.10f, 0.15f)
            var frame = 0L
            engine.step(0L) // The loop's first frame integrates one 60Hz frame.
            while (engine.isActive && time < 2f) {
                frame++
                val nanos = frame * 1_000_000_000L / 240 // 240Hz frames, to see the peak
                engine.step(nanos)
                time = nanos * 1e-9f + 1f / 60
                peak = max(peak, engine.curX[0])
                if (samples.isNotEmpty() && time >= samples.first()) {
                    assertEquals(response(time), engine.curX[0] / target, 0.05f, "t = $time, p = $p")
                    samples.removeAt(0)
                }
            }

            val overshoot = peak / target - 1f
            if (p == 0f) {
                // ζ = 0.85 overshoots ~0.0001 here, under the 0.0008 settle distance: it snaps on before the peak.
                assertEquals(0f, overshoot)
            } else {
                val analytic = exp(-PI.toFloat() * zeta / sqrt(1f - zeta * zeta))
                assertTrue(overshoot > 0.6f * analytic && overshoot < 1.05f * analytic, "overshoot $overshoot, p = $p")
            }
            assertFalse(engine.isActive)
            assertTrue(time < 0.45f, "settled after $time s, p = $p")
            assertEquals(target, engine.curX[0])
            assertEquals(0f, engine.curY[0])
        }
    }

    @Test
    fun aLongFrameGapIsCappedAtAThirtiethOfASecond() {
        fun engineAfterGap(gapNanos: Long): Float {
            val engine = MochiPhysicsEngine(1000, 1000)
            engine.grab(0.5f, 0.5f, 0.5f, 0.5f)
            engine.drag(0.55f, 0.5f)
            engine.release()
            engine.step(0L)
            engine.step(gapNanos)
            return engine.curX[0]
        }
        val capped = engineAfterGap(100_000_000L)
        assertTrue(capped > 0f)
        assertEquals(capped, engineAfterGap(5_000_000_000L))
    }

    @Test
    fun theFirstFrameAfterRestMovesTheDraggedPin() {
        // AC-02: the frame loop starts on the drag, so its first frame must move the pin; no earlier step primes it.
        val engine = MochiPhysicsEngine(1000, 1000)
        engine.grab(0.5f, 0.5f, 0.5f, 0.5f)
        engine.drag(0.55f, 0.5f)
        engine.step(123_456_789L)
        assertTrue(engine.curX[0] > 0f, "first frame moved ${engine.curX[0]}")
    }

    @Test
    fun nonFiniteInputChangesNothing() {
        val engine = MochiPhysicsEngine(1000, 1000)
        assertFalse(engine.grab(Float.NaN, 0.5f, 0.5f, 0.5f))
        assertFalse(engine.grab(0.5f, 0.5f, Float.POSITIVE_INFINITY, 0.5f))
        assertEquals(0, engine.pinCount)

        engine.pin(0.5f, 0.5f, 0.05f, 0f)
        val pins = engine.pins()
        assertTrue(engine.grab(0.5f, 0.5f, 0.5f, 0.5f))
        engine.drag(Float.NaN, 0.5f)
        engine.drag(0.5f, Float.NEGATIVE_INFINITY)
        assertFalse(engine.release()) // still where it started: no change, no Undo step
        assertEquals(pins, engine.pins())

        engine.params = MochiParams(intensity = Float.NaN, radiusRatio = Float.POSITIVE_INFINITY)
        assertTrue(engine.radius.isFinite() && engine.maxDelta.isFinite() && engine.bulge.isFinite())
        engine.run(1f)
        assertTrue(engine.curX[0].isFinite() && engine.curY[0].isFinite())
    }

    @Test
    fun reduceMotionSettlesOnReleaseWithoutOvershoot() {
        val engine = MochiPhysicsEngine(1000, 1000)
        engine.reduceMotion = true
        engine.grab(0.5f, 0.5f, 0.5f, 0.5f)
        engine.step(now)
        for (i in 1..3) {
            engine.drag(0.5f + 0.05f * i, 0.5f) // A fast drag: the pin lags and moves.
            now += 16_666_667L
            engine.step(now)
        }
        assertTrue(engine.release())

        val target = engine.targetX(0)
        assertEquals(target, engine.curX[0])
        assertFalse(engine.isActive)
        assertEquals(1, engine.run(1f), "settled in one frame")
        assertEquals(target, engine.curX[0], "no overshoot")
    }

    @Test
    fun cancelRestoresTheStateBeforeTheDrag() {
        val engine = MochiPhysicsEngine(1000, 1000)
        engine.pin(0.5f, 0.5f, 0.05f, 0f)
        val before = engine.pins()
        val cur = engine.curX[0]

        engine.grab(0.5f, 0.5f, 0.5f, 0.5f)
        engine.drag(0.6f, 0.6f)
        engine.run(0.1f)
        engine.cancel()
        assertEquals(before, engine.pins())
        assertEquals(cur, engine.curX[0])
        assertFalse(engine.isActive)

        engine.grab(0.2f, 0.2f, 0.2f, 0.2f)
        engine.drag(0.25f, 0.2f)
        engine.cancel()
        assertEquals(before, engine.pins())
    }

    @Test
    fun aTapAddsNoPin() {
        val engine = MochiPhysicsEngine(1000, 1000)
        engine.grab(0.5f, 0.5f, 0.5f, 0.5f)
        engine.run(0.05f)
        assertFalse(engine.release())
        assertEquals(0, engine.pinCount)
        assertFalse(engine.isActive)
    }

    @Test
    fun restoreRoundTripsThePinsAtRest() {
        val engine = MochiPhysicsEngine(1200, 900)
        engine.pin(0.3f, 0.4f, 0.1f, -0.05f)
        engine.pin(0.7f, 0.6f, -0.02f, 0.08f)
        val pins = engine.pins()

        engine.restore(emptyList())
        assertEquals(0, engine.pinCount)
        engine.restore(pins)

        assertEquals(pins, engine.pins())
        assertFalse(engine.isActive)
        for (i in 0 until 2) {
            assertEquals(engine.targetX(i), engine.curX[i])
            assertEquals(1f, engine.ramp[i])
        }
        assertTrue(abs(engine.curX[0]) > 0f)
    }
}

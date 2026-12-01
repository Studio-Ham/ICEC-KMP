package com.studioham.icec.feature.editor.mochi

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// The elastic springs: docs/specs/mochi-elastic.md 4.1절, 4.3절.

/** Live springs at most; a new grab past it takes the slot of the released spring shown the least (Δ9). */
internal const val MAX_SPRINGS = 8

/** The fixed physics step; a frame runs at most 8 of them. */
internal const val FIXED_DT = 1f / 240f

/** The influence radius `r`, physics space (short side = 1). It grows by up to 30% with the displacement. */
internal const val SPRING_RADIUS = 0.20f

/** The soft cap `L` of a drag target. NOT VERIFIED: tune it on a device. */
internal const val MAX_DELTA = 0.085f

/** The radial bulge. NOT VERIFIED: tune it on a device. */
internal const val BULGE = 0.085f

/** The rebound spring after a release: 7.5Hz, ζ 0.22. NOT VERIFIED: tune it in f = 7–8Hz, ζ = 0.20–0.25. */
private const val REBOUND_OMEGA = 2f * PI.toFloat() * 7.5f
private const val REBOUND_ZETA = 0.22f

/** The accessibility pull: `raw = (0, -0.5 r)`, shown as about 0.065. */
private const val CENTER_PULL = 0.5f * SPRING_RADIUS

private const val MAX_FRAME_DT = 1f / 30f

/** The first frame of a loop has no earlier frame time: it integrates one nominal 60Hz frame. */
private const val FIRST_FRAME_DT = 1f / 60f
private const val RAMP_SECONDS = 0.055f
private const val DRAG_OMEGA = 60f
private const val DRAG_ZETA = 0.90f
private const val SETTLE_DISTANCE = 0.0008f
private const val SETTLE_SPEED = 0.015f
private const val REGRAB_DISTANCE = 0.5f * SPRING_RADIUS
private const val NO_FRAME = Long.MIN_VALUE

/**
 * Up to [MAX_SPRINGS] damped springs on a [width] x [height] upright photo (spec 4.3절).
 *
 * Physics space has the short side = 1. A dragged spring follows the soft-clamped finger; a released one springs back
 * to `(0, 0)` with its velocity kept, then is removed. The per-spring arrays are open to [MochiMeshDeformer] for reads
 * without copies; only this class writes them. Not thread-safe: drive it from one thread.
 */
internal class MochiPhysicsEngine(
    val width: Int,
    val height: Int,
) {
    val scaleX = if (width >= height) width.toFloat() / height else 1f
    val scaleY = if (height > width) height.toFloat() / width else 1f

    var count = 0
        private set

    /** Spring origins, 0..1 on the upright original. */
    val originU = FloatArray(MAX_SPRINGS)
    val originV = FloatArray(MAX_SPRINGS)

    /** The shown displacement, physics space. */
    val curX = FloatArray(MAX_SPRINGS)
    val curY = FloatArray(MAX_SPRINGS)
    val velX = FloatArray(MAX_SPRINGS)
    val velY = FloatArray(MAX_SPRINGS)

    /** 0..1 over 55ms after a new grab, so a new spring fades into the overlap normalization. */
    val ramp = FloatArray(MAX_SPRINGS)

    /** Creation order: a tie gives up the oldest slot. */
    private val serial = LongArray(MAX_SPRINGS)
    private var nextSerial = 0L

    /** True: a release removes its spring in the same frame, with no rebound; released springs go at once. */
    var reduceMotion = false
        set(value) {
            field = value
            if (value) for (i in count - 1 downTo 0) if (i != dragIndex) remove(i)
        }

    /** The dragged spring, or -1. */
    var dragIndex = -1
        private set

    // The drag: target = softClamp(rawBase + d) + excess * max(0, 1 - |d| / r), d the finger move (spec 4.3절 재잡기).
    private var startFingerX = 0f
    private var startFingerY = 0f
    private var moveX = 0f
    private var moveY = 0f
    private var rawBaseX = 0f
    private var rawBaseY = 0f
    private var excessX = 0f
    private var excessY = 0f

    private var lastFrameNanos = NO_FRAME
    private var pendingTime = 0f

    /** False once no drag runs and every spring is gone: stop the frame loop (0fps). */
    val isActive: Boolean get() = dragIndex >= 0 || count > 0

    /**
     * Starts a drag on [origU], [origV], the touched point on the original (see [MochiMeshDeformer.toOriginal]), with
     * the finger at [fingerU], [fingerV] on the shown photo. Holds the nearest live spring within `0.5 r`, else adds
     * one, taking a slot at the cap. Returns false and changes nothing for a non-finite point or a running drag.
     */
    fun grab(
        origU: Float,
        origV: Float,
        fingerU: Float,
        fingerV: Float,
    ): Boolean {
        if (!origU.isFinite() || !origV.isFinite() || !fingerU.isFinite() || !fingerV.isFinite() || dragIndex >= 0) return false
        var index = -1
        var best = REGRAB_DISTANCE
        for (i in 0 until count) {
            val d = hypot((originU[i] - origU) * scaleX, (originV[i] - origV) * scaleY)
            if (d <= best) {
                index = i
                best = d
            }
        }
        if (index >= 0) {
            // The finger holds the moving material: no velocity, the shown displacement kept as the target.
            velX[index] = 0f
            velY[index] = 0f
            val length = hypot(curX[index], curY[index])
            val k = if (length > 0.999f * MAX_DELTA) 0.999f * MAX_DELTA / length else 1f
            val cx = curX[index] * k
            val cy = curY[index] * k
            val inverse = 1f / sqrt(1f - (cx * cx + cy * cy) / (MAX_DELTA * MAX_DELTA))
            rawBaseX = cx * inverse
            rawBaseY = cy * inverse
            excessX = curX[index] - cx
            excessY = curY[index] - cy
        } else {
            index = add(origU, origV)
            rawBaseX = 0f
            rawBaseY = 0f
            excessX = 0f
            excessY = 0f
        }
        dragIndex = index
        startFingerX = fingerU * scaleX
        startFingerY = fingerV * scaleY
        moveX = 0f
        moveY = 0f
        return true
    }

    /** Moves the finger to [fingerU], [fingerV] on the shown photo. */
    fun drag(
        fingerU: Float,
        fingerV: Float,
    ) {
        if (dragIndex < 0 || !fingerU.isFinite() || !fingerV.isFinite()) return
        moveX = fingerU * scaleX - startFingerX
        moveY = fingerV * scaleY - startFingerY
    }

    /** Ends the drag, a tap included: the target becomes `(0, 0)` and the rebound keeps the velocity. */
    fun release() {
        val i = dragIndex
        if (i < 0) return
        dragIndex = -1
        if (reduceMotion) remove(i)
    }

    /** The accessibility pull: a released spring at [origU], [origV] with `cur = softClamp(0, -0.5 r)`. */
    fun pulse(
        origU: Float,
        origV: Float,
    ) {
        if (!origU.isFinite() || !origV.isFinite() || reduceMotion) return
        addReleased(origU, origV, 0f, -CENTER_PULL * softClampScale(CENTER_PULL), 0f, 0f)
    }

    /** A released spring with `ramp = 1` and the given state; [pulse] and the takeover tests use it. */
    internal fun addReleased(
        origU: Float,
        origV: Float,
        cx: Float,
        cy: Float,
        vx: Float,
        vy: Float,
    ) {
        val i = add(origU, origV)
        curX[i] = cx
        curY[i] = cy
        velX[i] = vx
        velY[i] = vy
        ramp[i] = 1f
    }

    /** Spec ClearActiveDeformImmediate: every spring and the drag go, with no rebound. */
    fun clear() {
        count = 0
        dragIndex = -1
        stopClock()
    }

    /** Advances to the `withFrameNanos` time [frameNanos] in [FIXED_DT] steps. */
    fun step(frameNanos: Long) {
        pendingTime +=
            if (lastFrameNanos == NO_FRAME) FIRST_FRAME_DT else ((frameNanos - lastFrameNanos) * 1e-9f).coerceIn(0f, MAX_FRAME_DT)
        lastFrameNanos = frameNanos
        while (pendingTime >= FIXED_DT) {
            pendingTime -= FIXED_DT
            // Downward, so a removal moves an already stepped spring into the slot.
            for (i in count - 1 downTo 0) integrate(i)
        }
        if (!isActive) stopClock()
    }

    /** At rest, wherever it comes from: the next loop starts from its own first frame (`FIRST_FRAME_DT`). */
    private fun stopClock() {
        lastFrameNanos = NO_FRAME
        pendingTime = 0f
    }

    /**
     * A new spring at rest at the origin: a free slot, else the released spring with the smallest `|cur|`, so the mesh
     * loses the least shown displacement at once (spec 4.3절 상한과 자리 넘김).
     */
    private fun add(
        origU: Float,
        origV: Float,
    ): Int {
        var index = if (count < MAX_SPRINGS) count++ else -1
        if (index < 0) {
            var least = Float.MAX_VALUE
            for (i in 0 until count) {
                if (i == dragIndex) continue
                val shown = curX[i] * curX[i] + curY[i] * curY[i]
                if (index < 0 || shown < least || (shown == least && serial[i] < serial[index])) {
                    least = shown
                    index = i
                }
            }
        }
        originU[index] = origU
        originV[index] = origV
        curX[index] = 0f
        curY[index] = 0f
        velX[index] = 0f
        velY[index] = 0f
        ramp[index] = 0f
        serial[index] = nextSerial++
        return index
    }

    private fun remove(i: Int) {
        val last = --count
        if (i != last) {
            originU[i] = originU[last]
            originV[i] = originV[last]
            curX[i] = curX[last]
            curY[i] = curY[last]
            velX[i] = velX[last]
            velY[i] = velY[last]
            ramp[i] = ramp[last]
            serial[i] = serial[last]
            if (dragIndex == last) dragIndex = i
        }
        // A Reduce Motion release or switch can end the motion outside step().
        if (!isActive) stopClock()
    }

    /** One semi-implicit Euler step; a released spring at rest is removed (spec 4.3절 정착). */
    private fun integrate(i: Int) {
        if (ramp[i] < 1f) ramp[i] = min(1f, ramp[i] + FIXED_DT / RAMP_SECONDS)
        val dragging = i == dragIndex
        var tx = 0f
        var ty = 0f
        if (dragging) {
            val rx = rawBaseX + moveX
            val ry = rawBaseY + moveY
            val k = softClampScale(hypot(rx, ry))
            val fade = max(0f, 1f - hypot(moveX, moveY) / SPRING_RADIUS)
            tx = rx * k + excessX * fade
            ty = ry * k + excessY * fade
        }
        val omega = if (dragging) DRAG_OMEGA else REBOUND_OMEGA
        val damping = 2f * (if (dragging) DRAG_ZETA else REBOUND_ZETA) * omega
        velX[i] += (omega * omega * (tx - curX[i]) - damping * velX[i]) * FIXED_DT
        velY[i] += (omega * omega * (ty - curY[i]) - damping * velY[i]) * FIXED_DT
        curX[i] += velX[i] * FIXED_DT
        curY[i] += velY[i] * FIXED_DT
        if (!dragging && ramp[i] >= 1f && hypot(curX[i], curY[i]) < SETTLE_DISTANCE && hypot(velX[i], velY[i]) < SETTLE_SPEED) {
            remove(i)
        }
    }
}

/** The soft clamp `raw / hypot(1, |raw| / L)` as a factor on a raw vector of [length]. */
private fun softClampScale(length: Float) = 1f / hypot(1f, length / MAX_DELTA)

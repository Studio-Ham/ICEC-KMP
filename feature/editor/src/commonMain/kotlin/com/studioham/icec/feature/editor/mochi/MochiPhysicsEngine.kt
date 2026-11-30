package com.studioham.icec.feature.editor.mochi

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.min

// The pinned spring physics: docs/specs/mochi-deformation.md 2절.

/** Pins one photo keeps (AC-03). */
internal const val MAX_PIN_POINTS = 8

/** The fixed physics step; a frame runs at most 8 of them. */
internal const val FIXED_DT = 1f / 240f

private const val MAX_FRAME_DT = 1f / 30f

/** The first frame of a loop has no earlier frame time: it integrates one nominal 60Hz frame (AC-02). */
private const val FIRST_FRAME_DT = 1f / 60f
private const val RAMP_SECONDS = 0.055f
private const val DRAG_OMEGA = 60f
private const val DRAG_ZETA = 0.90f
private const val SETTLE_DISTANCE = 0.0008f
private const val SETTLE_SPEED = 0.015f
private const val NO_FRAME = Long.MIN_VALUE

private fun lerp(
    a: Float,
    b: Float,
    t: Float,
) = a + (b - a) * t

/**
 * Damped springs for up to [MAX_PIN_POINTS] pins on a [width] x [height] upright photo (spec 2절).
 *
 * Physics space has the short side = 1. Each pin springs its current delta `cur` toward the soft-clamped `rawDelta`
 * and keeps it after the release (변형 유지). The per-pin arrays are open to [MochiMeshDeformer] for reads without
 * copies; only this class writes them. Not thread-safe: drive it from one thread.
 */
internal class MochiPhysicsEngine(
    val width: Int,
    val height: Int,
) {
    val scaleX = if (width >= height) width.toFloat() / height else 1f
    val scaleY = if (height > width) height.toFloat() / width else 1f

    var pinCount = 0
        private set

    /** Pin origins, 0..1 on the upright original. */
    val originU = FloatArray(MAX_PIN_POINTS)
    val originV = FloatArray(MAX_PIN_POINTS)

    /** The drag before the soft clamp, in physics space. */
    val rawX = FloatArray(MAX_PIN_POINTS)
    val rawY = FloatArray(MAX_PIN_POINTS)

    /** The springing delta the mesh shows, in physics space. */
    val curX = FloatArray(MAX_PIN_POINTS)
    val curY = FloatArray(MAX_PIN_POINTS)

    /** 0..1 over 55ms after a new grab, so a new pin fades into the overlap normalization. */
    val ramp = FloatArray(MAX_PIN_POINTS)
    private val velX = FloatArray(MAX_PIN_POINTS)
    private val velY = FloatArray(MAX_PIN_POINTS)
    private val settled = BooleanArray(MAX_PIN_POINTS)

    /** The target length cap L. */
    var maxDelta = 0f
        private set
    var bulge = 0f
        private set

    /** The pin radius, physics space (short side = 1). */
    var radius = 0f
        private set
    private var omegaSq = 0f
    private var twoZetaOmega = 0f

    /** New targets apply at once (AC-11): every pin but the dragged one jumps to its new target. */
    var params = MochiParams()
        set(value) {
            field = value
            applyParams()
            for (i in 0 until pinCount) if (i != dragIndex) settle(i)
        }

    /** True: a release settles in the same frame, with no bounce (AC-19). */
    var reduceMotion = false

    /** The dragged pin, or -1. */
    var dragIndex = -1
        private set
    private var dragNew = false
    private var startFingerX = 0f
    private var startFingerY = 0f
    private var initialRawX = 0f
    private var initialRawY = 0f
    private var backupCurX = 0f
    private var backupCurY = 0f
    private var backupVelX = 0f
    private var backupVelY = 0f
    private var backupRamp = 0f
    private var backupSettled = false

    private var lastFrameNanos = NO_FRAME
    private var pendingTime = 0f

    init {
        applyParams()
    }

    /** False once every pin rests on its target and no drag runs: stop the frame loop (0fps). */
    val isActive: Boolean
        get() {
            if (dragIndex >= 0) return true
            for (i in 0 until pinCount) if (!settled[i]) return true
            return false
        }

    fun targetX(i: Int) = rawX[i] * targetScale(i)

    fun targetY(i: Int) = rawY[i] * targetScale(i)

    /**
     * Starts a drag on [origU], [origV], the touched point on the original (see [MochiMeshDeformer.toOriginal]), with
     * the finger at [fingerU], [fingerV] on the shown photo. Regrabs the nearest pin within half the radius (AC-04),
     * else adds one. Returns false and changes nothing when [MAX_PIN_POINTS] pins exist (AC-03).
     */
    fun grab(
        origU: Float,
        origV: Float,
        fingerU: Float,
        fingerV: Float,
    ): Boolean {
        if (!origU.isFinite() || !origV.isFinite() || !fingerU.isFinite() || !fingerV.isFinite()) return false
        if (dragIndex >= 0) release()
        var index = -1
        var best = radius * 0.5f
        for (i in 0 until pinCount) {
            val d = hypot((originU[i] - origU) * scaleX, (originV[i] - origV) * scaleY)
            if (d <= best) {
                index = i
                best = d
            }
        }
        dragNew = index < 0
        if (dragNew) {
            if (pinCount == MAX_PIN_POINTS) return false
            index = pinCount++
            originU[index] = origU
            originV[index] = origV
            rawX[index] = 0f
            rawY[index] = 0f
            curX[index] = 0f
            curY[index] = 0f
            velX[index] = 0f
            velY[index] = 0f
            ramp[index] = 0f
        } else {
            backupCurX = curX[index]
            backupCurY = curY[index]
            backupVelX = velX[index]
            backupVelY = velY[index]
            backupRamp = ramp[index]
            backupSettled = settled[index]
        }
        settled[index] = false
        dragIndex = index
        startFingerX = fingerU * scaleX
        startFingerY = fingerV * scaleY
        initialRawX = rawX[index]
        initialRawY = rawY[index]
        return true
    }

    fun drag(
        fingerU: Float,
        fingerV: Float,
    ) {
        val i = dragIndex
        if (i < 0 || !fingerU.isFinite() || !fingerV.isFinite()) return
        rawX[i] = initialRawX + fingerU * scaleX - startFingerX
        rawY[i] = initialRawY + fingerV * scaleY - startFingerY
    }

    /**
     * Ends the drag; the pin keeps its delta and springs onto its target. Returns whether the drag changed a pin
     * (an Undo step). A drag that never moved is cancelled, so a tap adds no invisible pin.
     */
    fun release(): Boolean {
        val i = dragIndex
        if (i < 0) return false
        if (rawX[i] == initialRawX && rawY[i] == initialRawY) {
            cancel()
            return false
        }
        dragIndex = -1
        if (reduceMotion) settle(i)
        return true
    }

    /** Undoes the current drag: a new pin goes, a regrabbed pin gets its state back (AC-06). */
    fun cancel() {
        val i = dragIndex
        if (i < 0) return
        dragIndex = -1
        if (dragNew) {
            pinCount-- // A new pin is always the last.
            return
        }
        rawX[i] = initialRawX
        rawY[i] = initialRawY
        curX[i] = backupCurX
        curY[i] = backupCurY
        velX[i] = backupVelX
        velY[i] = backupVelY
        ramp[i] = backupRamp
        settled[i] = backupSettled
    }

    /** Advances to the `withFrameNanos` time [frameNanos] in [FIXED_DT] steps and returns [isActive]. */
    fun step(frameNanos: Long): Boolean {
        pendingTime +=
            if (lastFrameNanos == NO_FRAME) FIRST_FRAME_DT else ((frameNanos - lastFrameNanos) * 1e-9f).coerceIn(0f, MAX_FRAME_DT)
        lastFrameNanos = frameNanos
        while (pendingTime >= FIXED_DT) {
            pendingTime -= FIXED_DT
            for (i in 0 until pinCount) if (!settled[i]) integrate(i)
        }
        val active = isActive
        if (!active) {
            // The next loop starts from its own first frame.
            lastFrameNanos = NO_FRAME
            pendingTime = 0f
        }
        return active
    }

    /** The pins for Undo. */
    fun pins(): List<PinnedDeformPoint> = List(pinCount) { PinnedDeformPoint(originU[it], originV[it], rawX[it], rawY[it]) }

    /** Replaces every pin, each at rest on its target (Undo, Redo, ResetDeform), and ends any drag. */
    fun restore(pins: List<PinnedDeformPoint>) {
        dragIndex = -1
        pinCount = min(pins.size, MAX_PIN_POINTS)
        for (i in 0 until pinCount) {
            val pin = pins[i]
            originU[i] = pin.originU
            originV[i] = pin.originV
            rawX[i] = pin.rawDeltaX
            rawY[i] = pin.rawDeltaY
            settle(i)
        }
    }

    private fun applyParams() {
        // A NaN would pass coerceIn and spread through every pin: it takes the default instead.
        val defaults = MochiParams()
        val p = (params.intensity.takeUnless { it.isNaN() } ?: defaults.intensity).coerceIn(0f, 1f)
        radius = (params.radiusRatio.takeUnless { it.isNaN() } ?: defaults.radiusRatio).coerceIn(0.12f, 0.30f)
        maxDelta = radius * lerp(0.20f, 0.65f, p)
        bulge = lerp(0.03f, 0.14f, p)
        val omega = 2f * PI.toFloat() * lerp(2.5f, 3.5f, p)
        omegaSq = omega * omega
        twoZetaOmega = 2f * lerp(0.85f, 0.65f, p) * omega
    }

    /** The soft clamp `target = raw / hypot(1, |raw| / L)` as a factor on raw. */
    private fun targetScale(i: Int): Float {
        val length = hypot(rawX[i], rawY[i])
        return if (length > 1e-6f) 1f / hypot(1f, length / maxDelta) else 0f
    }

    private fun settle(i: Int) {
        curX[i] = targetX(i)
        curY[i] = targetY(i)
        velX[i] = 0f
        velY[i] = 0f
        ramp[i] = 1f
        settled[i] = true
    }

    /** One semi-implicit Euler step (spec 2절). */
    private fun integrate(i: Int) {
        if (ramp[i] < 1f) ramp[i] = min(1f, ramp[i] + FIXED_DT / RAMP_SECONDS)
        val k = targetScale(i)
        val tx = rawX[i] * k
        val ty = rawY[i] * k
        val dragging = i == dragIndex
        val wSq = if (dragging) DRAG_OMEGA * DRAG_OMEGA else omegaSq
        val damping = if (dragging) 2f * DRAG_ZETA * DRAG_OMEGA else twoZetaOmega
        velX[i] += (wSq * (tx - curX[i]) - damping * velX[i]) * FIXED_DT
        velY[i] += (wSq * (ty - curY[i]) - damping * velY[i]) * FIXED_DT
        curX[i] += velX[i] * FIXED_DT
        curY[i] += velY[i] * FIXED_DT
        val resting = hypot(tx - curX[i], ty - curY[i]) < SETTLE_DISTANCE && hypot(velX[i], velY[i]) < SETTLE_SPEED
        if (!dragging && ramp[i] >= 1f && resting) settle(i)
    }
}

package com.studioham.icec.feature.editor.mochi

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

// The elastic springs: docs/specs/mochi-elastic.md 4.1절, 4.3절.

/** Live springs at most, one per region; a new spring past it takes the slot of the released spring shown the least (Δ9). */
internal const val MAX_SPRINGS = 8

/** The fixed physics step; a frame runs at most 8 of them. */
internal const val FIXED_DT = 1f / 240f

/**
 * The finger distance `r`, physics space (short side = 1): a regrab's part over `L` fades out over `r` of finger
 * travel, and the accessibility pull is `0.5 r`. It does not limit the moved area: the whole grabbed region moves.
 */
internal const val SPRING_RADIUS = 0.20f

/** The soft cap `L` of the engine tests. The screen passes [PULL_LIMIT]. */
internal const val MAX_DELTA = 0.085f

/**
 * The soft cap `L` of the screen (spec 4.1절): a light hand resistance, so a short pull follows the finger (99% at
 * 0.1) and a long one still moves far (85% at 0.57). The front layer stretches instead of folding, so no area guard
 * caps it. NOT VERIFIED: tune it on a device.
 */
internal const val PULL_LIMIT = 0.9f

/**
 * The rebound spring after a release: 7.5Hz, ζ 0.28. Build 10 had ζ 0.22: the spec pull's first peak goes from 48.5% to
 * 39% of the released displacement, and it rests in 0.33s, not 0.47s. NOT VERIFIED: tune it in f = 7–8Hz, ζ = 0.25–0.30.
 */
private const val REBOUND_OMEGA = 2f * PI.toFloat() * 7.5f
private const val REBOUND_ZETA = 0.28f

/** The accessibility pull: `raw = (0, -0.5 r)`, shown as about 0.065. */
private const val CENTER_PULL = 0.5f * SPRING_RADIUS

private const val MAX_FRAME_DT = 1f / 30f

/** The first frame of a loop has no earlier frame time: it integrates one nominal 60Hz frame. */
private const val FIRST_FRAME_DT = 1f / 60f
private const val DRAG_OMEGA = 60f
private const val DRAG_ZETA = 0.90f
private const val SETTLE_DISTANCE = 0.0008f
private const val SETTLE_SPEED = 0.015f
private const val NO_FRAME = Long.MIN_VALUE

/** The pointer of the engine calls that give none: one finger. */
internal const val SOLO_POINTER = 0L

/**
 * One finger on one spring. The target is `softClamp(rawBase + d) + excess * max(0, 1 - |d| / r)`, `d` = the finger
 * move (spec 4.3절 재잡기), under the soft cap [limit] fixed at the grab.
 */
private class Drag(
    val pointer: Long,
    val startX: Float,
    val startY: Float,
    val rawBaseX: Float,
    val rawBaseY: Float,
    val excessX: Float,
    val excessY: Float,
    val limit: Float,
) {
    var moveX = 0f
    var moveY = 0f
}

/**
 * Up to [MAX_SPRINGS] damped springs on a [width] x [height] upright photo, one per region (spec 4.3절).
 *
 * Physics space has the short side = 1. A dragged spring follows the soft-clamped finger; a released one springs back
 * to `(0, 0)` with its velocity kept, then is removed. Each spring runs on its own, so a region rebounds while another
 * is dragged. Each finger (pointer id) holds at most one spring, and each spring at most one finger (spec 8절). The
 * per-spring arrays are open to [MochiMeshDeformer] for reads without copies; only this class writes them. Not
 * thread-safe: drive it from one thread.
 */
internal class MochiPhysicsEngine(
    val width: Int,
    val height: Int,
) {
    val scaleX = if (width >= height) width.toFloat() / height else 1f
    val scaleY = if (height > width) height.toFloat() / width else 1f

    var count = 0
        private set

    /** The [MochiRegions] id each spring moves. */
    val region = IntArray(MAX_SPRINGS)

    /** Spring origins, 0..1 on the upright original: the first grab point, kept until the spring rests. */
    val originU = FloatArray(MAX_SPRINGS)
    val originV = FloatArray(MAX_SPRINGS)

    /** The shown displacement, physics space. */
    val curX = FloatArray(MAX_SPRINGS)
    val curY = FloatArray(MAX_SPRINGS)
    val velX = FloatArray(MAX_SPRINGS)
    val velY = FloatArray(MAX_SPRINGS)

    /** The last grab or creation order: the latest is drawn and hit first; a takeover tie gives up the oldest. */
    val serial = LongArray(MAX_SPRINGS)
    private var nextSerial = 0L

    /** The finger on each spring, or null for a released one. */
    private val drags = arrayOfNulls<Drag>(MAX_SPRINGS)

    /** True: a release removes its spring in the same frame, with no rebound; released springs go at once. */
    var reduceMotion = false
        set(value) {
            field = value
            if (value) for (i in count - 1 downTo 0) if (drags[i] == null) remove(i)
        }

    /** The latest grabbed spring that a finger holds, or -1. */
    val dragIndex: Int
        get() {
            var latest = -1
            for (i in 0 until count) if (drags[i] != null && (latest < 0 || serial[i] > serial[latest])) latest = i
            return latest
        }

    /** True while a finger holds a spring: a touch stream with a grab is not a pinch (spec 8절). */
    val isDragging: Boolean get() = (0 until count).any { drags[it] != null }

    /** True when [pointer] holds a spring. */
    fun holds(pointer: Long): Boolean = heldBy(pointer) >= 0

    private fun heldBy(pointer: Long): Int = (0 until count).firstOrNull { drags[it]?.pointer == pointer } ?: -1

    private var lastFrameNanos = NO_FRAME
    private var pendingTime = 0f

    /** False once no drag runs and every spring is gone: stop the frame loop (0fps). */
    val isActive: Boolean get() = count > 0

    /**
     * Starts a drag of [region] on [origU], [origV], the touched point on the original (see
     * [MochiMeshDeformer.toOriginal]), with the finger at [fingerU], [fingerV] on the shown photo, and the soft cap
     * [limit] until its release, by finger [pointer]. It holds the live spring of [region] wherever it is touched, and
     * adds one only when none lives. Returns false and changes nothing for a non-finite point, a cap not above 0, a
     * [pointer] that holds a spring, a [region] another finger holds, or [MAX_SPRINGS] held springs.
     */
    fun grab(
        origU: Float,
        origV: Float,
        fingerU: Float,
        fingerV: Float,
        limit: Float = MAX_DELTA,
        region: Int = 0,
        pointer: Long = SOLO_POINTER,
    ): Boolean {
        if (!origU.isFinite() || !origV.isFinite() || !fingerU.isFinite() || !fingerV.isFinite() || holds(pointer)) return false
        if (!(limit > 0f && limit.isFinite())) return false
        var index = indexOf(region)
        if (index >= 0 && drags[index] != null) return false
        var rawBaseX = 0f
        var rawBaseY = 0f
        var excessX = 0f
        var excessY = 0f
        if (index >= 0) {
            // The finger holds the moving material: no velocity, the shown displacement kept as the target.
            velX[index] = 0f
            velY[index] = 0f
            val length = hypot(curX[index], curY[index])
            val k = if (length > 0.999f * limit) 0.999f * limit / length else 1f
            val cx = curX[index] * k
            val cy = curY[index] * k
            val inverse = 1f / sqrt(1f - (cx * cx + cy * cy) / (limit * limit))
            rawBaseX = cx * inverse
            rawBaseY = cy * inverse
            excessX = curX[index] - cx
            excessY = curY[index] - cy
        } else {
            index = add(region, origU, origV)
            if (index < 0) return false
        }
        drags[index] = Drag(pointer, fingerU * scaleX, fingerV * scaleY, rawBaseX, rawBaseY, excessX, excessY, limit)
        serial[index] = nextSerial++
        return true
    }

    /** Moves finger [pointer] to [fingerU], [fingerV] on the shown photo. */
    fun drag(
        fingerU: Float,
        fingerV: Float,
        pointer: Long = SOLO_POINTER,
    ) {
        if (!fingerU.isFinite() || !fingerV.isFinite()) return
        val drag = drags.getOrNull(heldBy(pointer)) ?: return
        drag.moveX = fingerU * scaleX - drag.startX
        drag.moveY = fingerV * scaleY - drag.startY
    }

    /**
     * Ends the drag of finger [pointer] only, a tap included: the target becomes `(0, 0)` and the rebound keeps the
     * velocity. Returns false when [pointer] holds nothing.
     */
    fun release(pointer: Long = SOLO_POINTER): Boolean {
        val i = heldBy(pointer)
        if (i < 0) return false
        drags[i] = null
        if (reduceMotion) remove(i)
        return true
    }

    /** Releases every finger (a cancelled touch stream or a mode change); returns false when none held a spring. */
    fun releaseAll(): Boolean {
        var any = false
        for (i in count - 1 downTo 0) {
            if (drags[i] == null) continue
            drags[i] = null
            any = true
            if (reduceMotion) remove(i)
        }
        return any
    }

    /**
     * The accessibility pull of [region]: its spring released at `cur = softClamp(0, -0.5 r)` under [limit], `vel = 0`;
     * a live spring of [region] restarts from there, unless the finger holds it.
     */
    fun pulse(
        origU: Float,
        origV: Float,
        limit: Float = MAX_DELTA,
        region: Int = 0,
    ) {
        if (!origU.isFinite() || !origV.isFinite() || !(limit > 0f && limit.isFinite()) || reduceMotion) return
        val live = indexOf(region)
        if (live >= 0 && drags[live] != null) return
        if (live >= 0) remove(live)
        addReleased(origU, origV, 0f, -CENTER_PULL * softClampScale(CENTER_PULL, limit), 0f, 0f, region)
    }

    /** A released spring of [region] with the given state; [pulse] and the takeover tests use it. */
    internal fun addReleased(
        origU: Float,
        origV: Float,
        cx: Float,
        cy: Float,
        vx: Float,
        vy: Float,
        region: Int = 0,
    ) {
        val i = add(region, origU, origV)
        if (i < 0) return
        curX[i] = cx
        curY[i] = cy
        velX[i] = vx
        velY[i] = vy
    }

    /**
     * The regions were labeled again (a face result in Pull mode, spec 4.6절): each spring takes [regionAt] of its
     * origin. A mask in Pull mode only grows, so regions only merge; of two springs in one region a dragged one, else
     * the latest, stays, and the other goes at once with its finger. A dragged spring off every region stays.
     */
    fun retarget(regionAt: (u: Float, v: Float) -> Int) {
        for (i in 0 until count) region[i] = regionAt(originU[i], originV[i])
        val held = { j: Int -> drags[j] != null }
        for (i in count - 1 downTo 0) {
            val wins = { j: Int ->
                j != i && region[j] == region[i] && ((held(j) && !held(i)) || (held(j) == held(i) && serial[j] > serial[i]))
            }
            if ((region[i] < 0 && !held(i)) || (0 until count).any(wins)) remove(i)
        }
    }

    /** The live spring of [region], or -1. */
    fun indexOf(region: Int): Int = (0 until count).firstOrNull { this.region[it] == region } ?: -1

    /** Spec ClearActiveDeformImmediate: every spring and the drag go, with no rebound. */
    fun clear() {
        drags.fill(null)
        count = 0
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
     * loses the least shown displacement at once (spec 4.3절 상한과 자리 넘김). Returns -1 when fingers hold every slot.
     */
    private fun add(
        region: Int,
        origU: Float,
        origV: Float,
    ): Int {
        var index = if (count < MAX_SPRINGS) count++ else -1
        if (index < 0) {
            var least = Float.MAX_VALUE
            for (i in 0 until count) {
                if (drags[i] != null) continue
                val shown = curX[i] * curX[i] + curY[i] * curY[i]
                if (index < 0 || shown < least || (shown == least && serial[i] < serial[index])) {
                    least = shown
                    index = i
                }
            }
            if (index < 0) return -1
        }
        drags[index] = null
        this.region[index] = region
        originU[index] = origU
        originV[index] = origV
        curX[index] = 0f
        curY[index] = 0f
        velX[index] = 0f
        velY[index] = 0f
        serial[index] = nextSerial++
        return index
    }

    private fun remove(i: Int) {
        val last = --count
        if (i != last) {
            region[i] = region[last]
            originU[i] = originU[last]
            originV[i] = originV[last]
            curX[i] = curX[last]
            curY[i] = curY[last]
            velX[i] = velX[last]
            velY[i] = velY[last]
            serial[i] = serial[last]
            drags[i] = drags[last]
        }
        drags[last] = null
        // A Reduce Motion release or switch can end the motion outside step().
        if (!isActive) stopClock()
    }

    /** One semi-implicit Euler step; a released spring at rest is removed (spec 4.3절 정착). */
    private fun integrate(i: Int) {
        val drag = drags[i]
        val dragging = drag != null
        var tx = 0f
        var ty = 0f
        if (drag != null) {
            val rx = drag.rawBaseX + drag.moveX
            val ry = drag.rawBaseY + drag.moveY
            val k = softClampScale(hypot(rx, ry), drag.limit)
            val fade = max(0f, 1f - hypot(drag.moveX, drag.moveY) / SPRING_RADIUS)
            tx = rx * k + drag.excessX * fade
            ty = ry * k + drag.excessY * fade
        }
        val omega = if (dragging) DRAG_OMEGA else REBOUND_OMEGA
        val damping = 2f * (if (dragging) DRAG_ZETA else REBOUND_ZETA) * omega
        velX[i] += (omega * omega * (tx - curX[i]) - damping * velX[i]) * FIXED_DT
        velY[i] += (omega * omega * (ty - curY[i]) - damping * velY[i]) * FIXED_DT
        curX[i] += velX[i] * FIXED_DT
        curY[i] += velY[i] * FIXED_DT
        if (!dragging && hypot(curX[i], curY[i]) < SETTLE_DISTANCE && hypot(velX[i], velY[i]) < SETTLE_SPEED) {
            remove(i)
        }
    }
}

/** The soft clamp `raw / hypot(1, |raw| / L)` as a factor on a raw vector of [length], `L` = [limit]. */
private fun softClampScale(
    length: Float,
    limit: Float,
) = 1f / hypot(1f, length / limit)

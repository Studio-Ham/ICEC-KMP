package com.studioham.icec.feature.editor.mochi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import com.studioham.icec.designsystem.IcecColors
import com.studioham.icec.media.graphics.MaskOverlaySurface
import com.studioham.icec.media.graphics.drawsFreeMeshes

// The high-frequency half of the screen state: docs/specs/mochi-elastic.md 3절, 4.5절.

/** The mask overlay color in Mask mode (spec 5절): NeonLime at alpha 0.45. */
private val MaskOverlayColor = IcecColors.NeonLime.copy(alpha = 0.45f)

/**
 * The 60/120fps simulation of one loaded photo, outside `MochiUiState`, so a frame never re-emits it (spec 3절).
 *
 * [MochiEditViewModel] edits the springs and the mask and calls [refresh] or [flushMask]. The screen runs [runFrames]
 * while [runsFrameLoop] is true, and draws [renderer] and, in Mask mode, [maskOverlay] in the draw phase, where reading
 * [frameTick] redraws them after each change. The native drawing objects are built on first use, so tests without
 * native bitmaps never build them. Not thread-safe: use it on the main thread only.
 */
internal class MochiSimulationState(
    /** The upright preview, long side at most 2048px. */
    val image: ImageBitmap,
    /** Null when [image] has no alpha channel. */
    val alphaMap: MochiAlphaMap?,
) {
    val physics = MochiPhysicsEngine(image.width, image.height)
    val mask = MochiMaskBuffer(image.width, image.height, alphaMap)
    val regions = MochiRegions(mask)
    val deformer = MochiMeshDeformer(physics, regions, mask.width, mask.height, drawsFreeMeshes)

    val renderer by lazy { MochiRenderer(image, physics, deformer, regions, mask.width, mask.height) }

    private val overlayLazy =
        lazy {
            MaskOverlaySurface(mask.width, mask.height).also {
                it.update(mask.pixels, MaskOverlayColor, 0, 0, mask.width, mask.height)
            }
        }

    /** The mask overlay, [MochiMaskBuffer] size. Mask mode always shows the original mesh, so it needs no mesh. */
    val maskOverlay by overlayLazy

    /** True while a spring moves or a drag runs. */
    var isPhysicsActive by mutableStateOf(false)
        private set

    /** False in the background: the frame loop stops. */
    var isForeground by mutableStateOf(true)

    /** Counts mesh and mask changes. Read it in the draw phase to redraw after each change. */
    var frameTick by mutableIntStateOf(0)
        private set

    /** Run the `withFrameNanos` loop only while this is true; else the screen draws nothing new (0fps). */
    val runsFrameLoop: Boolean get() = isPhysicsActive && isForeground

    /** Called when a [refresh] finds the springs at rest after motion: the original mesh is drawn from then on. */
    var onSettled: (() -> Unit)? = null

    init {
        refresh()
    }

    /** One frame of the loop: steps the springs, then draws the mesh. The last frame draws the original mesh. */
    fun frame(frameNanos: Long) {
        physics.step(frameNanos)
        refresh()
    }

    /** The frame loop, for a `LaunchedEffect(runsFrameLoop)`. */
    suspend fun runFrames() {
        while (runsFrameLoop) withFrameNanos(::frame)
    }

    /** Recomputes the front layer meshes from the current springs and mask, and starts or stops the frame loop. */
    fun refresh() {
        // Labels only while something moves, so a paint stroke never pays for them.
        if (physics.count > 0) syncRegions()
        deformer.update()
        frameTick++
        val wasActive = isPhysicsActive
        isPhysicsActive = physics.isActive
        if (wasActive && !isPhysicsActive) onSettled?.invoke()
    }

    /** Applies the mask changes to the overlay, the grab search and the mesh. */
    fun flushMask() {
        if (!mask.flush()) return
        if (overlayLazy.isInitialized()) {
            maskOverlay.update(mask.pixels, MaskOverlayColor, mask.changedLeft, mask.changedTop, mask.changedRight, mask.changedBottom)
        }
        refresh()
    }

    /** Spec ClearActiveDeformImmediate: every spring and the drag go at once, the mesh is the original, the loop stops. */
    fun clearActiveDeformImmediate() {
        physics.clear()
        refresh()
    }

    /**
     * Starts a drag at shown point (u, v) when a region is there (spec 4.2절): the latest moving layer first, through its
     * mesh, then the resting paint. The original point under the finger must pass the grab predicate in that region. A
     * region that another finger holds does not grab again (spec 8절).
     */
    fun grab(
        u: Float,
        v: Float,
        pointer: Long = SOLO_POINTER,
    ): Boolean {
        // AC-24: a pull starts only on the shown photo (0..1, finite); a moving layer outside its square edge never grabs.
        if (u !in 0f..1f || v !in 0f..1f) return false
        syncRegions()
        for (i in (0 until physics.count).sortedByDescending { physics.serial[it] }) {
            val id = physics.region[i]
            val origin = deformer.toOriginal(id, u, v) ?: continue
            if (mask.grabbable(origin.x, origin.y) && regions.at(origin.x, origin.y) == id) {
                return physics.grab(origin.x, origin.y, u, v, PULL_LIMIT, id, pointer)
            }
        }
        if (!mask.grabbable(u, v)) return false
        return physics.grab(u, v, u, v, PULL_LIMIT, regions.at(u, v), pointer)
    }

    /** `칠한 영역 당겼다 놓기` on the region at [accessibilityPoint] (spec 4.7절); false when no point passes. */
    fun pulse(): Boolean {
        val point = accessibilityPoint() ?: return false
        syncRegions()
        physics.pulse(point.x, point.y, PULL_LIMIT, regions.at(point.x, point.y))
        return true
    }

    /** `칠한 영역 당겼다 놓기`: the photo center when it passes, else the kept point nearest it (spec 4.7절). */
    fun accessibilityPoint(): Offset? =
        Offset(0.5f, 0.5f).takeIf { mask.grabbable(it.x, it.y) } ?: mask.nearestGrabbable(physics.scaleX, physics.scaleY)

    /** After a mask change the region ids change: each spring takes the region of its origin. */
    private fun syncRegions() {
        if (!regions.sync()) return
        physics.retarget(regions::at)
        deformer.forget()
    }
}

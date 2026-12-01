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
    val deformer = MochiMeshDeformer(physics)
    val mask = MochiMaskBuffer(image.width, image.height, deformer.mesh, alphaMap)
    private val mesh = deformer.mesh

    /** The shown vertex positions in [image] pixels, the [MochiRenderer] format; rewritten in place. */
    val deformedPixels = FloatArray(mesh.vertexCount * 2)

    private val rendererLazy = lazy { MochiRenderer(image, mesh, deformedPixels) }
    val renderer by rendererLazy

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

    /** Recomputes the mesh from the current springs and mask, and starts or stops the frame loop. */
    fun refresh() {
        deformer.update(mask)
        val cols = mesh.cols
        val stride = cols + 1
        val w = image.width
        val h = image.height
        val offsets = deformer.displacementUv
        for (k in 0 until mesh.vertexCount) {
            // The texel exactly as MochiRenderer computes it, so a zero offset stays on its texel.
            deformedPixels[2 * k] = (k % stride) * w / cols.toFloat() + offsets[2 * k] * w
            deformedPixels[2 * k + 1] = (k / stride) * h / mesh.rows.toFloat() + offsets[2 * k + 1] * h
        }
        if (rendererLazy.isInitialized()) renderer.invalidate()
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

    /** The original point under the shown point (u, v), or null when a grab may not start there (spec 4.2절). */
    fun grabPoint(
        u: Float,
        v: Float,
    ): Offset? {
        if (!(u in 0f..1f && v in 0f..1f)) return null
        return deformer.toOriginal(u, v).takeIf { mask.grabbable(it.x, it.y) }
    }

    /** `칠한 영역 당겼다 놓기`: the photo center when it passes, else the kept point nearest it (spec 4.7절). */
    fun accessibilityPoint(): Offset? =
        Offset(0.5f, 0.5f).takeIf { mask.grabbable(it.x, it.y) } ?: mask.nearestGrabbable(physics.scaleX, physics.scaleY)
}

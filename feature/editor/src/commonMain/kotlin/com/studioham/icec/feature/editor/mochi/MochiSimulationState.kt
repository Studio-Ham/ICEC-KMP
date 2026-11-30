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

// The high-frequency half of the screen state: docs/specs/mochi-deformation.md 7절 (상태 이중 구조와 프레임 루프).

/** The mask overlay color in Mask mode (spec 4절): NeonLime at alpha 0.45. */
private val MaskOverlayColor = IcecColors.NeonLime.copy(alpha = 0.45f)

/**
 * The 60/120fps simulation of one loaded photo, outside `MochiUiState`, so a frame never re-emits it (spec 7절).
 *
 * [MochiEditViewModel] edits the pins and the mask and calls [refresh] or [flushMask]. The screen runs [runFrames]
 * while [runsFrameLoop] is true, and draws [renderer] and [maskRenderer] in the draw phase, where reading [frameTick]
 * redraws them after each change. The native drawing objects are built on first use, so tests without native
 * bitmaps never build them. Not thread-safe: use it on the main thread only.
 */
internal class MochiSimulationState(
    /** The upright preview, long side at most 2048px. */
    val image: ImageBitmap,
    /** Null when [image] has no alpha channel. */
    val alphaMap: MochiAlphaMap?,
) {
    val physics = MochiPhysicsEngine(image.width, image.height)
    val deformer = MochiMeshDeformer(physics)
    val mask = MochiMaskBuffer(image.width, image.height, deformer.mesh)
    private val mesh = deformer.mesh

    /** The shown vertex positions in [image] pixels, the [MochiRenderer] format; rewritten in place. */
    val deformedPixels = FloatArray(mesh.vertexCount * 2)
    private val pixel = IntArray(1)

    private val rendererLazy = lazy { MochiRenderer(image, mesh, deformedPixels) }
    val renderer by rendererLazy

    private val overlayLazy =
        lazy {
            MaskOverlaySurface(mask.width, mask.height).also {
                it.update(mask.pixels, MaskOverlayColor, 0, 0, mask.width, mask.height)
            }
        }

    /** The mask overlay over the upright photo, [MochiMaskBuffer] size. */
    val maskOverlay by overlayLazy

    private val maskRendererLazy = lazy { MochiRenderer(maskOverlay.image, mesh, deformedPixels) }

    /** [maskOverlay] through the photo's mesh, so paint stays under the finger on a deformed photo. */
    val maskRenderer by maskRendererLazy

    /** True while a spring moves or a drag runs. */
    var isPhysicsActive by mutableStateOf(false)
        private set

    /** False in the background: the frame loop stops (AC-16). */
    var isForeground by mutableStateOf(true)

    /** Counts mesh and mask changes. Read it in the draw phase to redraw after each change. */
    var frameTick by mutableIntStateOf(0)
        private set

    /** Run the `withFrameNanos` loop only while this is true; else the screen draws nothing new (0fps). */
    val runsFrameLoop: Boolean get() = isPhysicsActive && isForeground

    init {
        refresh()
    }

    /** One frame of the loop: steps the springs, then draws the mesh. The last frame draws the settled mesh. */
    fun frame(frameNanos: Long) {
        physics.step(frameNanos)
        refresh()
    }

    /** The frame loop, for a `LaunchedEffect(runsFrameLoop)`. */
    suspend fun runFrames() {
        while (runsFrameLoop) withFrameNanos(::frame)
    }

    /** Recomputes the mesh from the current pins and mask, and starts or stops the frame loop. */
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
        if (maskRendererLazy.isInitialized()) maskRenderer.invalidate()
        frameTick++
        isPhysicsActive = physics.isActive
    }

    /** Applies the mask changes to the overlay and the mesh. */
    fun flushMask() {
        if (!mask.flush()) return
        if (overlayLazy.isInitialized()) {
            maskOverlay.update(mask.pixels, MaskOverlayColor, mask.changedLeft, mask.changedTop, mask.changedRight, mask.changedBottom)
            if (maskRendererLazy.isInitialized()) maskRenderer.invalidate(imageChanged = true)
        }
        refresh()
    }

    /**
     * The original point under the shown point (u, v), or null when a grab may not start there: outside the photo,
     * alpha under [MIN_WEIGHT], or a fixed area of the custom mask (spec 2절). [showsOriginal]: the screen shows the
     * undeformed photo, so the point is its own original.
     */
    fun grabPoint(
        u: Float,
        v: Float,
        showsOriginal: Boolean,
    ): Offset? {
        if (u !in 0f..1f || v !in 0f..1f) return null
        val o = toOriginal(u, v, showsOriginal)
        return o.takeIf { grabbable(it.x, it.y, alphaAt(it.x, it.y)) }
    }

    /**
     * AC-18: the grabbable point on the original nearest the photo center, or null when there is none (transparent,
     * or a custom mask only over transparent pixels).
     */
    fun accessibilityPoint(): Offset? {
        if (grabbable(0.5f, 0.5f, alphaAt(0.5f, 0.5f))) return Offset(0.5f, 0.5f)
        // At a map pixel center the alpha map holds the preview pixel there, so the scan agrees with grabPoint.
        var best: Offset? = null
        var bestDistance = Float.MAX_VALUE
        for (y in 0 until mask.height) {
            for (x in 0 until mask.width) {
                val u = (x + 0.5f) / mask.width
                val v = (y + 0.5f) / mask.height
                val du = (u - 0.5f) * physics.scaleX
                val dv = (v - 0.5f) * physics.scaleY
                val distance = du * du + dv * dv
                if (distance < bestDistance && grabbable(u, v, alphaMap?.alphaAt(u, v) ?: 1f)) {
                    best = Offset(u, v)
                    bestDistance = distance
                }
            }
        }
        return best ?: previewPoint()
    }

    /**
     * N01: the same search over the preview pixels, row by row, for an opaque area thinner than a map pixel. It runs
     * only when the map finds nothing; without alpha the mask, at map size, has nothing finer to find.
     */
    private fun previewPoint(): Offset? {
        if (alphaMap == null || alphaMap.isFullyTransparent) return null
        val row = IntArray(image.width)
        var best: Offset? = null
        var bestDistance = Float.MAX_VALUE
        for (y in 0 until image.height) {
            image.readPixels(row, startY = y, height = 1)
            val v = (y + 0.5f) / image.height
            val dv = (v - 0.5f) * physics.scaleY
            for (x in 0 until image.width) {
                val u = (x + 0.5f) / image.width
                val du = (u - 0.5f) * physics.scaleX
                val distance = du * du + dv * dv
                if (distance < bestDistance && grabbable(u, v, (row[x] ushr 24) / 255f)) {
                    best = Offset(u, v)
                    bestDistance = distance
                }
            }
        }
        return best
    }

    /** A pin may start on original point (u, v) with this [alpha]: opaque enough and, with a custom mask, painted. */
    private fun grabbable(
        u: Float,
        v: Float,
        alpha: Float,
    ) = alpha >= MIN_WEIGHT && (!mask.hasCustomMask || mask.weightAt(u, v) >= MIN_WEIGHT)

    /** The preview alpha at (u, v), 0..1, from the pixel itself: the 512px alpha map misses thin areas (AC-14). */
    private fun alphaAt(
        u: Float,
        v: Float,
    ): Float {
        if (alphaMap == null) return 1f
        val x = (u * image.width).toInt().coerceIn(0, image.width - 1)
        val y = (v * image.height).toInt().coerceIn(0, image.height - 1)
        image.readPixels(pixel, startX = x, startY = y, width = 1, height = 1)
        return (pixel[0] ushr 24) / 255f
    }

    fun toOriginal(
        u: Float,
        v: Float,
        showsOriginal: Boolean,
    ): Offset = if (showsOriginal) Offset(u, v) else deformer.toOriginal(u, v)
}

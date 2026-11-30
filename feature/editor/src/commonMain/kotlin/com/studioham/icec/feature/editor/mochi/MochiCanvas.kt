package com.studioham.icec.feature.editor.mochi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.VertexMode
import androidx.compose.ui.graphics.Vertices
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.studioham.icec.designsystem.IcecColors
import com.studioham.icec.designsystem.Pretendard
import com.studioham.icec.designsystem.ZoomState
import com.studioham.icec.designsystem.fitRect
import com.studioham.icec.designsystem.rememberZoomState
import com.studioham.icec.designsystem.zoomable
import com.studioham.icec.feature.editor.resources.Res
import com.studioham.icec.feature.editor.resources.mochi_accessibility_canvas
import com.studioham.icec.feature.editor.resources.mochi_accessibility_canvas_state
import com.studioham.icec.feature.editor.resources.mochi_accessibility_center
import com.studioham.icec.feature.editor.resources.mochi_accessibility_reset_deform
import com.studioham.icec.feature.editor.resources.mochi_accessibility_undo_last
import com.studioham.icec.feature.editor.resources.mochi_accessibility_zoom_reset
import com.studioham.icec.feature.editor.resources.mochi_full_area
import com.studioham.icec.feature.editor.resources.mochi_image_loading
import com.studioham.icec.feature.editor.resources.mochi_original
import com.studioham.icec.feature.editor.resources.mochi_selected_area
import com.studioham.icec.feature.editor.resources.mochi_zoom_value
import com.studioham.icec.media.graphics.createLinearImageShader
import com.studioham.icec.media.graphics.drawMeshGrid
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

// The interactive photo: docs/specs/mochi-deformation.md 5절 (좌표 변환과 제스처), 6절 (렌더링), 7절 (프레임 루프).

/**
 * The deformed photo with pinch zoom (1–4x) and pan for two fingers; one finger deforms or paints, by [MochiUiState.toolMode].
 * A second finger cancels the unfinished drag or stroke, and no edit starts again until every finger lifts (AC-06).
 */
@Composable
internal fun MochiCanvas(
    state: MochiUiState,
    simulation: MochiSimulationState?,
    zoom: ZoomState,
    onIntent: (MochiIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Edits at the screen side would start Android's edge back gesture; keep them out of that zone (at least 16dp).
    val inset = WindowInsets.systemGestures.only(WindowInsetsSides.Horizontal).union(WindowInsets(16.dp, 16.dp, 16.dp, 16.dp))
    Box(modifier.fillMaxSize().windowInsetsPadding(inset), contentAlignment = Alignment.Center) {
        if (simulation == null) {
            val fallback = stringResource(Res.string.mochi_accessibility_canvas)
            Box(Modifier.fillMaxSize().semantics { contentDescription = fallback }, contentAlignment = Alignment.Center) {
                // A failed load leaves the area empty; its Snackbar says why.
                if (!state.imageLoadFailed) {
                    BasicText(
                        stringResource(Res.string.mochi_image_loading),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = TextStyle(Color.White, 16.sp, FontWeight.SemiBold, fontFamily = Pretendard()),
                    )
                }
            }
            return@Box
        }
        // The frame loop runs only while a spring moves or a drag runs, in the foreground (0fps otherwise, AC-05, AC-16).
        LaunchedEffect(simulation, simulation.runsFrameLoop) { if (simulation.runsFrameLoop) simulation.runFrames() }
        val image = simulation.image
        val imageSize = Size(image.width.toFloat(), image.height.toFloat())
        Box(Modifier.aspectRatio(imageSize.width / imageSize.height).clip(RoundedCornerShape(12.dp))) {
            Photo(state, simulation, zoom, onIntent, Modifier.fillMaxSize())
            if (state.isComparingOriginal) OriginalBadge(Modifier.align(Alignment.TopStart).padding(12.dp))
        }
    }
}

@Composable
private fun Photo(
    state: MochiUiState,
    simulation: MochiSimulationState,
    zoom: ZoomState,
    onIntent: (MochiIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val image = simulation.image
    val imageSize = Size(image.width.toFloat(), image.height.toFloat())
    val mode by rememberUpdatedState(state.toolMode)
    val send by rememberUpdatedState(onIntent)
    val overlay = remember(simulation) { OverlayMesh(simulation) }
    val paint = remember { Paint() }
    val density = LocalDensity.current
    val checker = if (state.hasTransparency) remember(density) { checkerBrush(with(density) { 8.dp.toPx() }) } else null
    var viewport by remember { mutableStateOf(Size.Zero) }
    // Recomposes only when the spoken zoom changes, not on every pinch step.
    val zoomLabel by remember(zoom) { derivedStateOf { zoomLabel(zoom.scale) } }
    val description =
        pluralStringResource(
            Res.plurals.mochi_accessibility_canvas_state,
            state.pinnedPointCount,
            state.pinnedPointCount,
            stringResource(Res.string.mochi_zoom_value, zoomLabel),
            stringResource(if (state.hasCustomMask) Res.string.mochi_selected_area else Res.string.mochi_full_area),
        )
    val center = stringResource(Res.string.mochi_accessibility_center)
    val undo = stringResource(Res.string.mochi_accessibility_undo_last)
    val reset = stringResource(Res.string.mochi_accessibility_reset_deform)
    val zoomReset = stringResource(Res.string.mochi_accessibility_zoom_reset)
    Canvas(
        modifier
            .onSizeChanged { viewport = it.toSize() }
            .semantics {
                contentDescription = description
                // AC-18: a deformation from start to save without a drag.
                customActions =
                    listOfNotNull(
                        action(center, state.canAccessibilityAddCenterDeform) { send(MochiIntent.AccessibilityAddCenterDeform) },
                        action(undo, state.canUndo) { send(MochiIntent.Undo) },
                        action(reset, state.canResetDeform) { send(MochiIntent.ResetDeform) },
                        CustomAccessibilityAction(zoomReset) {
                            // The screen owns the zoom; one step back to 1x around the center.
                            val fit = fitRect(imageSize, viewport)
                            zoom.onGesture(viewport.center, Offset.Zero, 1f / zoom.scale, fit, viewport)
                            true
                        },
                    )
            }.pointerInput(simulation) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val deform = mode == MochiToolMode.Deform
                    val uv = { position: Offset ->
                        val shown = zoom.photoRect(imageSize, size.toSize())
                        Offset((position.x - shown.left) / shown.width, (position.y - shown.top) / shown.height)
                    }
                    val start = uv(down.position)
                    send(if (deform) MochiIntent.DeformDragStart(start.x, start.y) else MochiIntent.MaskStrokeStart(start.x, start.y))
                    var editing = true
                    try {
                        do {
                            val event = awaitPointerEvent()
                            if (editing) {
                                val finger = event.changes.firstOrNull { it.id == down.id }
                                when {
                                    // Not consumed, so `zoomable` below takes the pinch.
                                    event.changes.count { it.pressed } >= 2 -> {
                                        send(if (deform) MochiIntent.DeformDragCancel else MochiIntent.MaskStrokeCancel)
                                        editing = false
                                    }

                                    finger == null || !finger.pressed -> {
                                        send(if (deform) MochiIntent.DeformDragEnd else MochiIntent.MaskStrokeEnd)
                                        editing = false
                                    }

                                    finger.positionChanged() -> {
                                        val at = uv(finger.position)
                                        send(if (deform) MochiIntent.DeformDragMove(at.x, at.y) else MochiIntent.MaskStrokeMove(at.x, at.y))
                                        finger.consume()
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        // A gesture cut off (the node left, a new key) must not leave a drag or stroke open.
                        if (editing) send(if (deform) MochiIntent.DeformDragCancel else MochiIntent.MaskStrokeCancel)
                    }
                }
            }
            // After the edit input, so a pinch reaches the zoom while one finger stays with the edit (spec 5절).
            .zoomable(zoom, singleFingerPan = false, key = imageSize) { fitRect(imageSize, it) },
    ) {
        // Reading the tick here redraws after each frame, mesh or mask change without recomposing (spec 7절).
        val tick = simulation.frameTick
        val shown = zoom.photoRect(imageSize, size)
        checker?.let { drawRect(it, shown.topLeft, shown.size) }
        drawIntoCanvas { canvas ->
            canvas.save()
            canvas.translate(shown.left, shown.top)
            canvas.scale(shown.width / image.width, shown.height / image.height)
            if (state.isComparingOriginal) canvas.drawImage(image, Offset.Zero, paint) else simulation.renderer.draw(canvas)
            if (state.toolMode == MochiToolMode.Mask) {
                if (state.isComparingOriginal) {
                    val mask = simulation.maskOverlay.image
                    canvas.drawImageRect(
                        mask,
                        IntOffset.Zero,
                        IntSize(mask.width, mask.height),
                        IntOffset.Zero,
                        IntSize(image.width, image.height),
                        paint,
                    )
                } else {
                    overlay.draw(canvas, tick)
                }
            }
            canvas.restore()
        }
    }
}

/**
 * The mask overlay through the photo's mesh, so paint stays under the finger on a deformed photo. [MochiRenderer]
 * keeps its shader, and an iOS shader holds a copy of a mutable bitmap, so this one builds the shader and the
 * [Vertices] again after each frame, mesh or mask change, and reuses them while nothing changes.
 */
private class OverlayMesh(
    private val simulation: MochiSimulationState,
) {
    private val image = simulation.maskOverlay.image
    private val mesh = simulation.deformer.mesh
    private val paint = Paint()
    private val textureCoordinates =
        List(mesh.vertexCount) {
            Offset((it % (mesh.cols + 1)) * image.width / mesh.cols.toFloat(), (it / (mesh.cols + 1)) * image.height / mesh.rows.toFloat())
        }
    private val colors = List(mesh.vertexCount) { Color.White }
    private val indices =
        buildList(mesh.cols * mesh.rows * 6) {
            for (r in 0 until mesh.rows) {
                for (c in 0 until mesh.cols) {
                    val v00 = r * (mesh.cols + 1) + c
                    val v01 = v00 + mesh.cols + 1
                    addAll(listOf(v00, v00 + 1, v01, v01, v00 + 1, v01 + 1))
                }
            }
        }
    private val positions =
        object : AbstractList<Offset>() {
            override val size get() = mesh.vertexCount

            override fun get(index: Int) = Offset(simulation.deformedPixels[index * 2], simulation.deformedPixels[index * 2 + 1])
        }
    private var tick = -1
    private var vertices: Vertices? = null
    private var shader: Shader? = null
    private val verticesProvider = {
        vertices ?: Vertices(VertexMode.Triangles, positions, textureCoordinates, colors, indices).also { vertices = it }
    }
    private val shaderProvider = { shader ?: createLinearImageShader(image).also { shader = it } }

    fun draw(
        canvas: Canvas,
        frameTick: Int,
    ) {
        if (tick != frameTick) {
            tick = frameTick
            vertices = null
            shader = null
        }
        canvas.drawMeshGrid(image, mesh.cols, mesh.rows, simulation.deformedPixels, paint, verticesProvider, shaderProvider)
    }
}

/** `원본` (Figma 656:1050): fixed on the canvas while the photo zooms. */
@Composable
internal fun OriginalBadge(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    BasicText(
        stringResource(Res.string.mochi_original),
        modifier
            .clip(shape)
            .background(BadgeFill)
            .border(1.dp, IcecColors.Hairline, shape)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        style = TextStyle(Color.White, 13.sp, FontWeight.SemiBold, fontFamily = Pretendard(), lineHeight = 20.sp),
    )
}

/** An 8dp [cell] checkerboard (Figma 652:493) as a repeating 2 x 2 tile under transparent pixels. */
private fun checkerBrush(cell: Float): ShaderBrush {
    val half = cell.roundToInt().coerceAtLeast(1)
    val tile = ImageBitmap(half * 2, half * 2)
    val canvas = Canvas(tile)
    val dark = Paint().apply { color = CheckerDark }
    val light = Paint().apply { color = CheckerLight }
    canvas.drawRect(0f, 0f, half * 2f, half * 2f, dark)
    canvas.drawRect(half.toFloat(), 0f, half * 2f, half.toFloat(), light)
    canvas.drawRect(0f, half.toFloat(), half.toFloat(), half * 2f, light)
    return ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
}

/** The zoom for screen readers: one decimal, without `.0` (`1`, `1.5`). */
private fun zoomLabel(scale: Float): String {
    val tenths = (scale * 10).roundToInt()
    return if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}

private fun action(
    label: String,
    enabled: Boolean,
    run: () -> Unit,
) = if (enabled) {
    CustomAccessibilityAction(label) {
        run()
        true
    }
} else {
    null
}

private val BadgeFill = Color(0xFF161616)
private val CheckerDark = Color(0xFF1C1C1C)
private val CheckerLight = Color(0xFF242424)

@Preview
@Composable
private fun MochiCanvasLoadingPreview() {
    MochiCanvas(MochiUiState(), null, rememberZoomState(), {})
}

@Preview
@Composable
private fun OriginalBadgePreview() {
    OriginalBadge()
}

package com.studioham.icec.feature.editor.mochi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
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
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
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
import com.studioham.icec.feature.editor.resources.mochi_accessibility_elastic_pull
import com.studioham.icec.feature.editor.resources.mochi_accessibility_paint_center
import com.studioham.icec.feature.editor.resources.mochi_accessibility_zoom_reset
import com.studioham.icec.feature.editor.resources.mochi_area_none
import com.studioham.icec.feature.editor.resources.mochi_area_set
import com.studioham.icec.feature.editor.resources.mochi_image_loading
import com.studioham.icec.feature.editor.resources.mochi_mode_paint
import com.studioham.icec.feature.editor.resources.mochi_mode_pull
import com.studioham.icec.feature.editor.resources.mochi_zoom_value
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

// The interactive photo: docs/specs/mochi-elastic.md 3절 (프레임 루프), 5절 (렌더링), 8절 (제스처), 9절 (시맨틱).

/**
 * The photo on a rounded surface, with pinch zoom (1–4x) and pan for two fingers; one finger paints or pulls, by
 * [MochiUiState.toolMode]. A second finger cancels the stroke or releases the drag, and no edit starts again until every
 * finger lifts (AC-08).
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
    val inset = WindowInsets.systemGestures.only(WindowInsetsSides.Horizontal).union(WindowInsets(left = 16.dp, right = 16.dp))
    Box(
        modifier
            .fillMaxSize()
            .windowInsetsPadding(inset)
            .clip(RoundedCornerShape(12.dp))
            .background(CanvasFill),
        contentAlignment = Alignment.Center,
    ) {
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
        // The frame loop runs only while a spring moves or a drag runs, in the foreground (0fps otherwise, AC-05, AC-13).
        LaunchedEffect(simulation, simulation.runsFrameLoop) { if (simulation.runsFrameLoop) simulation.runFrames() }
        Photo(state, simulation, zoom, onIntent, Modifier.fillMaxSize())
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
    val canPaintCenter by rememberUpdatedState(state.canAccessibilityPaintCenter)
    val canPull by rememberUpdatedState(state.canAccessibilityElasticPull)
    val paint = remember { Paint() }
    val density = LocalDensity.current
    val checker = if (state.hasTransparency) remember(density) { checkerBrush(with(density) { 8.dp.toPx() }) } else null
    var viewport by remember { mutableStateOf(Size.Zero) }
    // Recomposes only when the spoken zoom changes, not on every pinch step.
    val zoomLabel by remember(zoom) { derivedStateOf { zoomLabel(zoom.scale) } }
    val description =
        stringResource(
            Res.string.mochi_accessibility_canvas_state,
            stringResource(if (state.toolMode == MochiToolMode.Mask) Res.string.mochi_mode_paint else Res.string.mochi_mode_pull),
            stringResource(if (state.hasGrabbableMask) Res.string.mochi_area_set else Res.string.mochi_area_none),
            stringResource(Res.string.mochi_zoom_value, zoomLabel),
        )
    val paintCenter = stringResource(Res.string.mochi_accessibility_paint_center)
    val pull = stringResource(Res.string.mochi_accessibility_elastic_pull)
    val zoomReset = stringResource(Res.string.mochi_accessibility_zoom_reset)
    Canvas(
        modifier
            .onSizeChanged { viewport = it.toSize() }
            .semantics {
                contentDescription = description
                // AC-14: from an empty mask to the rebound without a drag. A stale call reports failure.
                customActions =
                    listOfNotNull(
                        if (state.canAccessibilityPaintCenter) {
                            CustomAccessibilityAction(paintCenter) {
                                canPaintCenter.also { if (it) send(MochiIntent.AccessibilityPaintCenterMask) }
                            }
                        } else {
                            null
                        },
                        if (state.canAccessibilityElasticPull) {
                            CustomAccessibilityAction(pull) { canPull.also { if (it) send(MochiIntent.AccessibilityTriggerElasticPull) } }
                        } else {
                            null
                        },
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
            // After the edit input, so a pinch reaches the zoom while one finger stays with the edit (spec 8절).
            .zoomable(zoom, singleFingerPan = false, key = imageSize) { fitRect(imageSize, it) },
    ) {
        // Reading the tick here redraws after each frame, mesh or mask change without recomposing (spec 3절).
        simulation.frameTick
        val shown = zoom.photoRect(imageSize, size)
        checker?.let { drawRect(it, shown.topLeft, shown.size) }
        drawIntoCanvas { canvas ->
            canvas.save()
            canvas.translate(shown.left, shown.top)
            canvas.scale(shown.width / image.width, shown.height / image.height)
            simulation.renderer.draw(canvas)
            // Mask mode always shows the original mesh, so the overlay needs no mesh (spec 5절).
            if (state.toolMode == MochiToolMode.Mask) {
                val mask = simulation.maskOverlay.image
                canvas.drawImageRect(
                    mask,
                    IntOffset.Zero,
                    IntSize(mask.width, mask.height),
                    IntOffset.Zero,
                    IntSize(image.width, image.height),
                    paint,
                )
            }
            canvas.restore()
        }
    }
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

private val CanvasFill = Color(0xFF161616)
private val CheckerDark = Color(0xFF1C1C1C)
private val CheckerLight = Color(0xFF242424)

@Preview
@Composable
private fun MochiCanvasLoadingPreview() {
    MochiCanvas(MochiUiState(), null, rememberZoomState(), {})
}

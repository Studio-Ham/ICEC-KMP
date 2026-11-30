package com.studioham.icec.feature.editor.mochi

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studioham.icec.designsystem.IcecColors
import com.studioham.icec.designsystem.Pretendard
import com.studioham.icec.feature.editor.SaveButton
import com.studioham.icec.feature.editor.resources.Res
import com.studioham.icec.feature.editor.resources.ic_mochi_brush
import com.studioham.icec.feature.editor.resources.ic_mochi_clear_area
import com.studioham.icec.feature.editor.resources.ic_mochi_compare
import com.studioham.icec.feature.editor.resources.ic_mochi_eraser
import com.studioham.icec.feature.editor.resources.ic_mochi_face
import com.studioham.icec.feature.editor.resources.ic_mochi_redo
import com.studioham.icec.feature.editor.resources.ic_mochi_reset
import com.studioham.icec.feature.editor.resources.ic_mochi_undo
import com.studioham.icec.feature.editor.resources.mochi_auto_face
import com.studioham.icec.feature.editor.resources.mochi_brush
import com.studioham.icec.feature.editor.resources.mochi_brush_size
import com.studioham.icec.feature.editor.resources.mochi_clear_area
import com.studioham.icec.feature.editor.resources.mochi_compare
import com.studioham.icec.feature.editor.resources.mochi_deform
import com.studioham.icec.feature.editor.resources.mochi_eraser
import com.studioham.icec.feature.editor.resources.mochi_face_loading
import com.studioham.icec.feature.editor.resources.mochi_intensity
import com.studioham.icec.feature.editor.resources.mochi_mask
import com.studioham.icec.feature.editor.resources.mochi_percent
import com.studioham.icec.feature.editor.resources.mochi_radius
import com.studioham.icec.feature.editor.resources.mochi_redo
import com.studioham.icec.feature.editor.resources.mochi_reset
import com.studioham.icec.feature.editor.resources.mochi_undo
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

// The controls under the photo: Figma 651:387 (변형) and 651:454 (영역 지정), Wiki ui-ux-spec 편집 화면 배치.

/**
 * History tools, mode tabs, the mode panel and `저장`, scrolling only when [modifier] caps them under their height.
 * [roomy]: the window is as tall as the Figma frame, so the panel keeps the Figma gap above `저장`.
 */
@Composable
internal fun MochiControls(
    state: MochiUiState,
    onIntent: (MochiIntent) -> Unit,
    modifier: Modifier = Modifier,
    roomy: Boolean = false,
) {
    // What the view model takes now; it ignores the rest, and the controls show it.
    val idle = state.imageLoaded && !state.autoMaskLoading
    val save = @Composable { SaveButton(state.canSave, { onIntent(MochiIntent.ClickSave) }) }
    BoxWithConstraints(modifier) {
        when {
            // A scrolling parent holds them at their full height.
            !constraints.hasBoundedHeight -> {
                Column {
                    Controls(state, idle, roomy, onIntent)
                    save()
                }
            }

            // The save button stays in view; the rest scrolls when the window is short.
            mochiPinsSave(maxHeight) -> {
                Column {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        Controls(state, idle, roomy, onIntent)
                    }
                    save()
                }
            }

            // N03: too short to pin it, the save button scrolls with the rest.
            else -> {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Controls(state, idle, roomy, onIntent)
                    save()
                }
            }
        }
    }
}

@Composable
private fun Controls(
    state: MochiUiState,
    idle: Boolean,
    roomy: Boolean,
    onIntent: (MochiIntent) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp), Arrangement.spacedBy(8.dp)) {
            val each = Modifier.weight(1f)
            MochiTool(Res.drawable.ic_mochi_undo, Res.string.mochi_undo, { onIntent(MochiIntent.Undo) }, each, idle && state.canUndo)
            MochiTool(Res.drawable.ic_mochi_redo, Res.string.mochi_redo, { onIntent(MochiIntent.Redo) }, each, idle && state.canRedo)
            MochiTool(
                Res.drawable.ic_mochi_compare,
                Res.string.mochi_compare,
                { onIntent(MochiIntent.ToggleCompareOriginal) },
                each,
                state.canCompareOriginal,
                selected = state.isComparingOriginal,
            )
            MochiTool(
                Res.drawable.ic_mochi_reset,
                Res.string.mochi_reset,
                { onIntent(MochiIntent.ResetDeform) },
                each,
                state.canResetDeform,
            )
        }
        ModeTabs(state.toolMode, idle, { onIntent(MochiIntent.SelectToolMode(it)) })
        val panel =
            @Composable { mode: MochiToolMode ->
                when (mode) {
                    MochiToolMode.Deform -> DeformPanel(state.params, idle, onIntent)
                    MochiToolMode.Mask -> MaskPanel(state, idle, onIntent)
                }
            }
        // Figma 651:387 · 651:454: both modes get the taller panel's height, so the photo and the tools stay put.
        Layout(
            content = {
                // Gate 3: a 150ms EaseOut crossfade with the height changed at once; Reduce Motion switches at once.
                AnimatedContent(state.toolMode, transitionSpec = { panelTransition(state.reduceMotion) }) { panel(it) }
                // Measured only, never placed: not drawn, not touched, and hidden from screen readers.
                MochiToolMode.entries.forEach { Box(Modifier.clearAndSetSemantics {}) { panel(it) } }
            },
        ) { measurables, constraints ->
            val free = constraints.copy(minHeight = 0)
            val tallest = measurables.drop(1).maxOf { it.measure(free).height }
            val height = if (roomy) maxOf(tallest, RoomyPanelHeight.roundToPx()) else tallest
            val shown = measurables.first().measure(constraints.copy(minHeight = height, maxHeight = maxOf(height, constraints.maxHeight)))
            layout(shown.width, height) { shown.place(0, 0) }
        }
    }
}

/**
 * Figma 651:387 · 651:454: 350dp from the mode tabs to the save button, less the button's own 16dp top padding. The
 * taller mask panel (about 271dp) ends 80dp above the button, the last deform slider 184dp.
 */
private val RoomyPanelHeight = 334.dp

private fun panelTransition(reduceMotion: Boolean): ContentTransform {
    val fade = tween<Float>(150, easing = EaseOut)
    // The size snaps, so the panel height changes at once while the contents crossfade.
    return if (reduceMotion) {
        ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = SizeTransform(clip = false) { _, _ -> snap() })
    } else {
        ContentTransform(fadeIn(fade), fadeOut(fade), sizeTransform = SizeTransform(clip = false) { _, _ -> snap() })
    }
}

/** `변형` and `영역 지정`: text tabs, the selected one in NeonLime (Figma 651:411, 651:413). */
@Composable
private fun ModeTabs(
    selected: MochiToolMode,
    enabled: Boolean,
    onSelect: (MochiToolMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 19.dp).selectableGroup(), Arrangement.spacedBy(16.dp)) {
        MochiToolMode.entries.forEach { mode ->
            val on = mode == selected
            Box(
                Modifier
                    .widthIn(min = 120.dp)
                    .heightIn(min = 48.dp)
                    .alpha(if (enabled) 1f else 0.35f)
                    .selectable(on, enabled, Role.Tab, onClick = { onSelect(mode) }),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicText(
                    stringResource(if (mode == MochiToolMode.Deform) Res.string.mochi_deform else Res.string.mochi_mask),
                    style = LabelStyle.copy(color = if (on) IcecColors.NeonLime else Color.White),
                )
            }
        }
    }
}

@Composable
private fun DeformPanel(
    params: MochiParams,
    enabled: Boolean,
    onIntent: (MochiIntent) -> Unit,
) {
    // A slider drag previews each value; its release records one Undo step (spec 7절 슬라이더 Undo 규칙).
    Column(Modifier.padding(top = 40.dp), Arrangement.spacedBy(14.dp)) {
        MochiSlider(
            Res.string.mochi_intensity,
            params.intensity,
            0f..1f,
            { onIntent(MochiIntent.PreviewParams(params.copy(intensity = it))) },
            { onIntent(MochiIntent.CommitParams(params.copy(intensity = it))) },
            enabled = enabled,
        )
        MochiSlider(
            Res.string.mochi_radius,
            params.radiusRatio,
            0.12f..0.30f,
            { onIntent(MochiIntent.PreviewParams(params.copy(radiusRatio = it))) },
            { onIntent(MochiIntent.CommitParams(params.copy(radiusRatio = it))) },
            enabled = enabled,
        )
    }
}

@Composable
private fun MaskPanel(
    state: MochiUiState,
    enabled: Boolean,
    onIntent: (MochiIntent) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), Arrangement.spacedBy(8.dp)) {
            val each = Modifier.weight(1f)
            MaskBrushTool.entries.forEach { tool ->
                val brush = tool == MaskBrushTool.Brush
                MochiTool(
                    if (brush) Res.drawable.ic_mochi_brush else Res.drawable.ic_mochi_eraser,
                    if (brush) Res.string.mochi_brush else Res.string.mochi_eraser,
                    { onIntent(MochiIntent.SelectMaskTool(tool)) },
                    each,
                    enabled,
                    selected = state.maskTool == tool,
                )
            }
            MochiTool(
                Res.drawable.ic_mochi_clear_area,
                Res.string.mochi_clear_area,
                { onIntent(MochiIntent.ClearMaskAll) },
                each,
                state.canClearMask,
            )
        }
        val brushSize = { ratio: Float -> onIntent(MochiIntent.ChangeBrushSize(ratio)) }
        MochiSlider(
            Res.string.mochi_brush_size,
            state.brushRadiusRatio,
            0.03f..0.20f,
            brushSize,
            brushSize,
            Modifier.padding(top = 52.dp),
            enabled,
        )
        FaceButton(
            state.autoMaskLoading,
            { onIntent(MochiIntent.RunAutoFaceMask) },
            Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp),
            enabled,
        )
    }
}

/**
 * Figma `Mochi/Tool` (651:382), BasicEdit's tool layout: a 24dp icon over a 14sp name, 68dp tall. Disabled shows the
 * icon at 38% and the name in MutedSlate; [selected] (null for plain buttons) shows both in NeonLime.
 */
@Composable
internal fun MochiTool(
    icon: DrawableResource,
    label: StringResource,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean? = null,
) {
    val on = selected == true
    Column(
        modifier
            .heightIn(min = 68.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (selected != null) Modifier.semantics { this.selected = selected } else Modifier)
            .padding(vertical = 8.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterHorizontally,
    ) {
        Image(
            painterResource(icon),
            null,
            Modifier.size(24.dp),
            alpha = if (enabled) 1f else 0.38f,
            colorFilter = if (on) ColorFilter.tint(IcecColors.NeonLime) else null,
        )
        BasicText(
            stringResource(label),
            style =
                TextStyle(
                    when {
                        on -> IcecColors.NeonLime
                        enabled -> Color.White
                        else -> IcecColors.MutedSlate
                    },
                    14.sp,
                    if (on) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = Pretendard(),
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp,
                ),
        )
    }
}

/**
 * A label and percent over a 4dp track with a 20dp thumb (Figma 651:397–651:402) in a 48dp touch row. A drag or tap
 * calls [onValueChange] and the release [onValueChangeFinished]. Screen readers get the range and 10% steps, each
 * committed at once.
 */
@Composable
internal fun MochiSlider(
    label: StringResource,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val change by rememberUpdatedState(onValueChange)
    val finish by rememberUpdatedState(onValueChangeFinished)
    val span = range.endInclusive - range.start
    val fraction = ((value - range.start) / span).coerceIn(0f, 1f)
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .semantics(mergeDescendants = true) {
                progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                if (enabled) {
                    setProgress { target ->
                        finish((value + if (target > value) span / 10 else -span / 10).coerceIn(range))
                        true
                    }
                } else {
                    disabled()
                }
            },
    ) {
        Row(Modifier.fillMaxWidth()) {
            BasicText(stringResource(label), Modifier.weight(1f), style = LabelStyle)
            BasicText(stringResource(Res.string.mochi_percent, (value * 100).roundToInt()), style = LabelStyle)
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .pointerInput(enabled, range) {
                    if (!enabled) return@pointerInput
                    val inset = TrackInset.toPx()
                    val valueAt = { x: Float -> range.start + span * ((x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f) }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var latest = valueAt(down.position.x)
                        change(latest)
                        horizontalDrag(down.id) {
                            latest = valueAt(it.position.x)
                            change(latest)
                            it.consume()
                        }
                        finish(latest)
                    }
                },
        ) {
            val inset = TrackInset.toPx()
            val track = size.width - 2 * inset
            val height = 4.dp.toPx()
            val top = (size.height - height) / 2
            val corner = CornerRadius(height / 2)
            drawRoundRect(IcecColors.MutedSlate, Offset(inset, top), Size(track, height), corner)
            drawRoundRect(IcecColors.NeonLime, Offset(inset, top), Size(track * fraction, height), corner)
            drawCircle(IcecColors.NeonLime, 10.dp.toPx(), Offset(inset + track * fraction, size.height / 2))
        }
    }
}

/** `얼굴 자동 선택` (Figma 651:481): ExitDialog's secondary button style; `얼굴 찾는 중...` at 40% while detecting. */
@Composable
internal fun FaceButton(
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = !loading,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(SecondaryFill)
            .border(1.dp, SecondaryStroke, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        Alignment.CenterVertically,
    ) {
        Image(painterResource(Res.drawable.ic_mochi_face), null, Modifier.size(24.dp))
        BasicText(
            stringResource(if (loading) Res.string.mochi_face_loading else Res.string.mochi_auto_face),
            style = TextStyle(Color.White, 15.sp, FontWeight.Bold, fontFamily = Pretendard(), lineHeight = 22.5.sp),
        )
    }
}

/** The track sits 4dp inside the row (Figma: track x 20–370 in a 16–374 row). */
private val TrackInset = 4.dp
private val SecondaryFill = Color(0xFF242424)
private val SecondaryStroke = Color(0xFF3A3A3A)
private val LabelStyle
    @Composable get() = TextStyle(Color.White, 16.sp, FontWeight.SemiBold, fontFamily = Pretendard())

@Preview
@Composable
private fun MochiControlsDeformPreview() {
    MochiControls(MochiUiState(imageLoaded = true, pinnedPointCount = 1, canUndo = true), {})
}

@Preview
@Composable
private fun MochiControlsMaskPreview() {
    MochiControls(MochiUiState(imageLoaded = true, toolMode = MochiToolMode.Mask, hasCustomMask = true), {})
}

@Preview
@Composable
private fun MochiControlsFaceLoadingPreview() {
    MochiControls(MochiUiState(imageLoaded = true, toolMode = MochiToolMode.Mask, autoMaskLoading = true), {})
}

@Preview
@Composable
private fun MochiSliderPreview() {
    MochiSlider(Res.string.mochi_radius, 0.20f, 0.12f..0.30f, {}, {})
}

@Preview
@Composable
private fun FaceButtonLoadingPreview() {
    FaceButton(loading = true, onClick = {})
}

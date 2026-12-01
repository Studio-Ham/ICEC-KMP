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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studioham.icec.designsystem.IcecColors
import com.studioham.icec.designsystem.Pretendard
import com.studioham.icec.feature.editor.resources.Res
import com.studioham.icec.feature.editor.resources.ic_mochi_brush
import com.studioham.icec.feature.editor.resources.ic_mochi_clear_area
import com.studioham.icec.feature.editor.resources.ic_mochi_deform
import com.studioham.icec.feature.editor.resources.ic_mochi_eraser
import com.studioham.icec.feature.editor.resources.ic_mochi_face
import com.studioham.icec.feature.editor.resources.ic_mochi_undo
import com.studioham.icec.feature.editor.resources.mochi_auto_face
import com.studioham.icec.feature.editor.resources.mochi_brush
import com.studioham.icec.feature.editor.resources.mochi_brush_size
import com.studioham.icec.feature.editor.resources.mochi_clear_area
import com.studioham.icec.feature.editor.resources.mochi_eraser
import com.studioham.icec.feature.editor.resources.mochi_face_loading
import com.studioham.icec.feature.editor.resources.mochi_mode_paint
import com.studioham.icec.feature.editor.resources.mochi_mode_pull
import com.studioham.icec.feature.editor.resources.mochi_percent
import com.studioham.icec.feature.editor.resources.mochi_pull_hint_body
import com.studioham.icec.feature.editor.resources.mochi_pull_hint_title
import com.studioham.icec.feature.editor.resources.mochi_tab_state_disabled
import com.studioham.icec.feature.editor.resources.mochi_undo
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

// The controls under the photo: Wiki ui-ux-spec 휴대폰 세로 배치, Figma 676:128 (칠하기) and 676:146 (당기기).

/**
 * The mode tabs and the mode panel, padded 12dp on top, 24dp below and 16dp on the sides. Both panels take the paint
 * panel's height (D-1), so switching modes never moves the canvas. The caller scrolls them when it caps their height.
 */
@Composable
internal fun MochiControls(
    state: MochiUiState,
    onIntent: (MochiIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp)) {
        ModeTabs(state, { onIntent(MochiIntent.SelectToolMode(it)) })
        Spacer(Modifier.height(16.dp))
        val panel =
            @Composable { mode: MochiToolMode ->
                when (mode) {
                    MochiToolMode.Mask -> PaintPanel(state, onIntent)
                    MochiToolMode.Deform -> PullHintCard()
                }
            }
        Layout(
            content = {
                // A 150ms EaseOut crossfade at a fixed height; Reduce Motion switches at once.
                AnimatedContent(state.toolMode, transitionSpec = { panelTransition(state.reduceMotion) }) { panel(it) }
                // Measured only, never placed: not drawn, not touched, and hidden from screen readers.
                MochiToolMode.entries.forEach { Box(Modifier.clearAndSetSemantics {}) { panel(it) } }
            },
        ) { measurables, constraints ->
            val free = constraints.copy(minHeight = 0)
            val height = measurables.drop(1).maxOf { it.measure(free).height }
            val shown = measurables.first().measure(constraints.copy(minHeight = height, maxHeight = maxOf(height, constraints.maxHeight)))
            layout(shown.width, height) { shown.place(0, 0) }
        }
    }
}

private fun panelTransition(reduceMotion: Boolean): ContentTransform {
    val fade = tween<Float>(150, easing = EaseOut)
    // The size snaps, so only the contents crossfade.
    return if (reduceMotion) {
        ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = SizeTransform(clip = false) { _, _ -> snap() })
    } else {
        ContentTransform(fadeIn(fade), fadeOut(fade), sizeTransform = SizeTransform(clip = false) { _, _ -> snap() })
    }
}

/**
 * `칠하기` and `당기기` (Figma `Mochi/Mode Tab` 680:139): half the width each, 48dp, a 3dp mark under the selected tab
 * and a 1dp line under both. `당기기` without a grabbable area looks disabled but stays a clickable tab, so a tap or a
 * screen reader reaches the view model's notice (spec 9절).
 */
@Composable
private fun ModeTabs(
    state: MochiUiState,
    onSelect: (MochiToolMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val disabled = stringResource(Res.string.mochi_tab_state_disabled)
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            MochiToolMode.entries.forEach { mode ->
                val on = mode == state.toolMode
                val looksDisabled = mode == MochiToolMode.Deform && !state.canEnterDeform
                Box(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .selectable(on, role = Role.Tab, onClick = { onSelect(mode) })
                        .then(if (looksDisabled) Modifier.semantics { stateDescription = disabled } else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        stringResource(if (mode == MochiToolMode.Mask) Res.string.mochi_mode_paint else Res.string.mochi_mode_pull),
                        style =
                            LabelStyle.copy(
                                color =
                                    when {
                                        on -> IcecColors.NeonLime
                                        looksDisabled -> IcecColors.MutedSlate
                                        else -> Color.White
                                    },
                                fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                    )
                    if (on) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(IcecColors.NeonLime),
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(IcecColors.Hairline))
    }
}

/** Brush, eraser and clear (68dp), the brush size and `얼굴 자동 선택`: 218dp at 100% text (Figma 676:128). */
@Composable
private fun PaintPanel(
    state: MochiUiState,
    onIntent: (MochiIntent) -> Unit,
) {
    // Face detection blocks only mask edits: tools and size stay (spec 4.6절, Figma 676:108).
    val loaded = state.imageLoaded
    Column {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            val each = Modifier.weight(1f)
            MaskBrushTool.entries.forEach { tool ->
                val brush = tool == MaskBrushTool.Brush
                MochiTool(
                    if (brush) Res.drawable.ic_mochi_brush else Res.drawable.ic_mochi_eraser,
                    if (brush) Res.string.mochi_brush else Res.string.mochi_eraser,
                    { onIntent(MochiIntent.SelectMaskTool(tool)) },
                    each,
                    loaded,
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
            Modifier.padding(top = 16.dp),
            loaded,
        )
        FaceButton(
            state.autoMaskLoading,
            { onIntent(MochiIntent.RunAutoFaceMask) },
            Modifier.padding(top = 18.dp),
            loaded && !state.autoMaskLoading && !state.isFullyTransparent,
        )
    }
}

/** `당기기 안내` (Figma 676:146): the only content of the pull panel. */
@Composable
internal fun PullHintCard(modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SecondaryFill)
            .padding(16.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Image(painterResource(Res.drawable.ic_mochi_deform), null, Modifier.size(24.dp))
            BasicText(stringResource(Res.string.mochi_pull_hint_title), style = LabelStyle.copy(lineHeight = 22.sp))
        }
        BasicText(
            stringResource(Res.string.mochi_pull_hint_body),
            style = TextStyle(IcecColors.MutedSlate, 14.sp, FontWeight.Medium, fontFamily = Pretendard(), lineHeight = 20.sp),
        )
    }
}

/** A 48dp icon button of the status row: `실행 취소` and `다시 실행`, the icon at 38% when disabled. */
@Composable
internal fun MochiIconButton(
    icon: DrawableResource,
    label: StringResource,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Image(
        painterResource(icon),
        stringResource(label),
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(12.dp),
        alpha = if (enabled) 1f else 0.38f,
    )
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
            BasicText(stringResource(label), Modifier.weight(1f), style = LabelStyle.copy(lineHeight = 20.sp))
            BasicText(stringResource(Res.string.mochi_percent, (value * 100).roundToInt()), style = LabelStyle.copy(lineHeight = 20.sp))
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

/** `얼굴 자동 선택` (Figma 651:481): the secondary button style; `얼굴 찾는 중...` at 40% while detecting. */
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
private fun MochiControlsPaintPreview() {
    MochiControls(MochiUiState(imageLoaded = true, hasRawMask = true, hasGrabbableMask = true), {})
}

@Preview
@Composable
private fun MochiControlsEmptyMaskPreview() {
    MochiControls(MochiUiState(imageLoaded = true), {})
}

@Preview
@Composable
private fun MochiControlsPullPreview() {
    MochiControls(MochiUiState(imageLoaded = true, hasGrabbableMask = true, toolMode = MochiToolMode.Deform), {})
}

@Preview
@Composable
private fun MochiControlsFaceLoadingPreview() {
    MochiControls(MochiUiState(imageLoaded = true, hasRawMask = true, hasGrabbableMask = true, autoMaskLoading = true), {})
}

@Preview
@Composable
private fun MochiSliderPreview() {
    MochiSlider(Res.string.mochi_brush_size, 0.08f, 0.03f..0.20f, {}, {})
}

@Preview
@Composable
private fun FaceButtonLoadingPreview() {
    FaceButton(loading = true, onClick = {})
}

@Preview
@Composable
private fun PullHintCardPreview() {
    PullHintCard()
}

@Preview
@Composable
private fun MochiIconButtonPreview() {
    MochiIconButton(Res.drawable.ic_mochi_undo, Res.string.mochi_undo, {})
}

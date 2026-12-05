package com.studioham.icec.feature.editor.mochi

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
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
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studioham.icec.designsystem.IcecColors
import com.studioham.icec.designsystem.Pretendard
import com.studioham.icec.feature.editor.resources.Res
import com.studioham.icec.feature.editor.resources.ic_mochi_brush
import com.studioham.icec.feature.editor.resources.ic_mochi_clear_area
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
import com.studioham.icec.feature.editor.resources.mochi_pull_hint_title
import com.studioham.icec.feature.editor.resources.mochi_tab_state_disabled
import com.studioham.icec.feature.editor.resources.mochi_undo
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

// The controls under the photo: Wiki ui-ux-spec 휴대폰 세로 배치, Figma 727:832 (칠하기) and 727:901 (당기기).

/**
 * The mode tabs and the mode panel, padded 12dp on top, [bottomPadding] below (24dp in one column, 16dp beside the
 * photo) and 16dp on the sides. Each panel keeps its own height (AC-22): the paint tools stay whole, and `당기기` shows
 * one hint line, so the canvas above grows in Pull mode. The height change runs [PANEL_RESIZE_MILLIS] (at once with
 * Reduce Motion). The caller scrolls them when it caps their height.
 */
@Composable
internal fun MochiControls(
    state: MochiUiState,
    onIntent: (MochiIntent) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 24.dp,
    panel: Transition<MochiToolMode> = updateTransition(state.toolMode),
) {
    Column(modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomPadding)) {
        ModeTabs(state, { onIntent(MochiIntent.SelectToolMode(it)) })
        Spacer(Modifier.height(16.dp))
        // A 150ms EaseOut crossfade and resize on [panel]; Reduce Motion switches at once.
        panel.AnimatedContent(transitionSpec = { panelTransition(state.reduceMotion) }) {
            when (it) {
                MochiToolMode.Mask -> PaintPanel(state, onIntent)
                MochiToolMode.Deform -> PullHint()
            }
        }
    }
}

/** How long the panel takes to change height between the modes; see [mochiPullReady]. */
private const val PANEL_RESIZE_MILLIS = 150

/**
 * Pull input opens only when [panel] has settled in Pull mode: its fade and resize are done, so the canvas above keeps
 * its size. A quick Pull, Paint, Pull change is still running, so it stays closed until the end.
 */
internal fun mochiPullReady(
    current: MochiToolMode,
    target: MochiToolMode,
    running: Boolean,
): Boolean = current == MochiToolMode.Deform && target == MochiToolMode.Deform && !running

private fun panelTransition(reduceMotion: Boolean): ContentTransform {
    // Clipped, so the tools never draw outside the shrinking panel.
    return if (reduceMotion) {
        ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = SizeTransform(clip = true) { _, _ -> snap() })
    } else {
        ContentTransform(
            fadeIn(tween(PANEL_RESIZE_MILLIS, easing = EaseOut)),
            fadeOut(tween(PANEL_RESIZE_MILLIS, easing = EaseOut)),
            sizeTransform = SizeTransform(clip = true) { _, _ -> tween(PANEL_RESIZE_MILLIS, easing = EaseOut) },
        )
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

/** Brush, eraser and clear (68dp), the brush size and `얼굴 자동 선택`: 218dp at 100% text (Figma 727:832). */
@Composable
private fun PaintPanel(
    state: MochiUiState,
    onIntent: (MochiIntent) -> Unit,
) {
    // Face detection blocks only mask edits: tools and size stay (spec 4.6절, Figma 727:867).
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
        MochiSlider(
            Res.string.mochi_brush_size,
            state.brushRadiusRatio,
            0.03f..0.20f,
            { onIntent(MochiIntent.ChangeBrushSize(it)) },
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

/** `당기기` (Figma 727:911, 727:874): one centered hint line under the tabs, never over the photo. */
@Composable
internal fun PullHint(modifier: Modifier = Modifier) {
    BasicText(
        stringResource(Res.string.mochi_pull_hint_title),
        modifier.fillMaxWidth(),
        style = TextStyle(IcecColors.MutedSlate, 14.sp, FontWeight.Medium, fontFamily = Pretendard(), textAlign = TextAlign.Center),
    )
}

/**
 * A 48dp icon button of the status row: `실행 취소` and `다시 실행`, the icon at 38% when disabled. The icon is 24dp,
 * or [iconSize] (16dp in the iOS glass capsule).
 */
@Composable
internal fun MochiIconButton(
    icon: DrawableResource,
    label: StringResource,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconSize: Dp = 24.dp,
) {
    Image(
        painterResource(icon),
        stringResource(label),
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding((48.dp - iconSize) / 2),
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
 * A screen reader step of [MochiSlider]: 10% of [range] from [value] toward [target], or null for a non-finite or
 * equal target and for a step the range end makes no change.
 */
internal fun sliderStep(
    value: Float,
    target: Float,
    range: ClosedFloatingPointRange<Float>,
): Float? {
    if (!target.isFinite() || target == value) return null
    val span = range.endInclusive - range.start
    val next = (value + if (target > value) span / 10 else -span / 10).coerceIn(range)
    return next.takeIf { it != value }
}

/**
 * A label and percent over a 4dp track with a 20dp thumb (Figma 727:859) in a 48dp touch row. A tap, or a drag
 * once it passes the horizontal touch slop, calls [onValueChange]; a vertical move goes to a scrolling parent and
 * changes nothing. Screen readers get the range and 10% steps ([sliderStep]).
 */
@Composable
internal fun MochiSlider(
    label: StringResource,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val change by rememberUpdatedState(onValueChange)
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
                        val next = sliderStep(value, target, range) ?: return@setProgress false
                        change(next)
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
                        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { move, _ -> move.consume() }
                        if (drag != null) {
                            change(valueAt(drag.position.x))
                            horizontalDrag(drag.id) {
                                change(valueAt(it.position.x))
                                it.consume()
                            }
                        } else {
                            // A tap: the finger rose before the slop, and no scrolling parent took the move.
                            val up = currentEvent.changes.firstOrNull { it.id == down.id }
                            if (up != null && !up.pressed && !up.isConsumed) change(valueAt(up.position.x))
                        }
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

/** `얼굴 자동 선택` (Figma 727:867): the secondary button style; `얼굴 찾는 중...` at 40% while detecting. */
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
    MochiSlider(Res.string.mochi_brush_size, 0.08f, 0.03f..0.20f, {})
}

@Preview
@Composable
private fun FaceButtonLoadingPreview() {
    FaceButton(loading = true, onClick = {})
}

@Preview
@Composable
private fun PullHintPreview() {
    PullHint()
}

@Preview
@Composable
private fun MochiIconButtonPreview() {
    MochiIconButton(Res.drawable.ic_mochi_undo, Res.string.mochi_undo, {})
}

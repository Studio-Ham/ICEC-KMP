package com.studioham.icec.feature.editor.mochi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.studioham.icec.designsystem.IcecColors
import com.studioham.icec.designsystem.Pretendard
import com.studioham.icec.designsystem.hingeSplit
import com.studioham.icec.designsystem.isSideBySide
import com.studioham.icec.designsystem.rememberZoomState
import com.studioham.icec.designsystem.separatingHinges
import com.studioham.icec.feature.editor.BackTopBar
import com.studioham.icec.feature.editor.resources.Res
import com.studioham.icec.feature.editor.resources.ic_mochi_redo
import com.studioham.icec.feature.editor.resources.ic_mochi_undo
import com.studioham.icec.feature.editor.resources.mochi_accessibility_elastic_done
import com.studioham.icec.feature.editor.resources.mochi_accessibility_elastic_done_reduced
import com.studioham.icec.feature.editor.resources.mochi_area_none
import com.studioham.icec.feature.editor.resources.mochi_area_set
import com.studioham.icec.feature.editor.resources.mochi_face_failed
import com.studioham.icec.feature.editor.resources.mochi_face_none
import com.studioham.icec.feature.editor.resources.mochi_image_load_failed
import com.studioham.icec.feature.editor.resources.mochi_no_opaque_area
import com.studioham.icec.feature.editor.resources.mochi_paint_first
import com.studioham.icec.feature.editor.resources.mochi_redo
import com.studioham.icec.feature.editor.resources.mochi_title
import com.studioham.icec.feature.editor.resources.mochi_undo
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.seconds

/**
 * Wiki 모찌 이미지 변형: paint an area of the photo, pull it, and let it spring back. In-app play only: nothing is
 * saved. [onExit] returns to the tool palette at once.
 */
@Composable
fun MochiEditScreen(
    viewModel: MochiEditViewModel,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // One notice at a time; a new one, even the same text again, replaces it and restarts its 4 seconds.
    var notice by remember { mutableStateOf<ShownNotice?>(null) }
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = {
        viewModel.onIntent(MochiIntent.RequestBack)
    })
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.effects.collect {
                when (it) {
                    MochiEffect.ExitToPalette -> onExit()
                    is MochiEffect.ShowNotice -> notice = ShownNotice(it.notice)
                }
            }
        }
    }
    // AC-13: the background stops the frame loop, drops the springs and cancels an unfinished stroke.
    LifecycleResumeEffect(viewModel) {
        viewModel.onIntent(MochiIntent.OnForeground)
        onPauseOrDispose { viewModel.onIntent(MochiIntent.OnBackground) }
    }
    // The system Reduce Motion setting zeroes the motion scale on both platforms.
    val motionScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val reduceMotion = (motionScale?.scaleFactor ?: 1f) == 0f
    LaunchedEffect(reduceMotion) { viewModel.onIntent(MochiIntent.UpdateReduceMotion(reduceMotion)) }
    notice?.let {
        LaunchedEffect(it) {
            delay(4.seconds)
            notice = null
        }
    }
    // A notice that is no longer true goes at once; the others keep their 4 seconds.
    LaunchedEffect(state.hasGrabbableMask) { if (notice?.notice?.outdatedBy(state) == true) notice = null }
    MochiEditContent(state, viewModel.simulation, notice?.notice, separatingHinges(), viewModel::onIntent, modifier)
}

/** A notice no longer true for [state]: `PaintAreaFirst` once some area grabs (brush, face result, paint center). */
internal fun MochiNotice.outdatedBy(state: MochiUiState) = this == MochiNotice.PaintAreaFirst && state.hasGrabbableMask

/** A notice event; identity, not equality, so the same notice again restarts its timer. */
private class ShownNotice(
    val notice: MochiNotice,
)

/**
 * The status row and the canvas, then the controls below, or beside on a wide window. A separating hinge puts them on
 * its two sides (Wiki ui-ux-spec Adaptive).
 */
@Composable
internal fun MochiEditContent(
    state: MochiUiState,
    simulation: MochiSimulationState?,
    notice: MochiNotice?,
    hinges: List<Rect>,
    onIntent: (MochiIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val beside = isSideBySide()
    // Hoisted so zoom survives switching layouts (rotation, window resize, hinge; AC-16).
    val zoom = rememberZoomState()
    var area by remember { mutableStateOf(Rect.Zero) }
    // [snackbarGap]: the Snackbar's bottom edge above the photo pane's, 16dp beside the controls and 0dp above them
    // (12dp above the mode tabs, Wiki ui-ux-spec 안내 Snackbar).
    val photo = @Composable { photoModifier: Modifier, snackbarGap: Dp ->
        Column(photoModifier) {
            StatusRow(state, onIntent)
            Box(Modifier.weight(1f)) {
                MochiCanvas(state, simulation, zoom, onIntent)
                notice?.let {
                    NoticeSnackbar(
                        it,
                        Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = snackbarGap),
                    )
                }
            }
        }
    }
    // The bottom padding: 24dp under a column, 16dp in a pane beside the photo (Wiki ui-ux-spec Adaptive).
    val controls = @Composable { controlsModifier: Modifier, bottom: Dp -> MochiControls(state, onIntent, controlsModifier, bottom) }
    Column(modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing)) {
        BackTopBar(Res.string.mochi_title, { onIntent(MochiIntent.RequestBack) })
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { area = it.boundsInWindow() }) {
            val px = LocalDensity.current
            val width = maxWidth
            val split = hingeSplit(area, hinges, with(px) { MinHingePane.toPx() })
            when {
                split?.vertical == true -> {
                    Row {
                        photo(Modifier.width(with(px) { split.first.toDp() }).fillMaxHeight(), 16.dp)
                        Spacer(Modifier.width(with(px) { split.gap.toDp() }))
                        controls(Modifier.weight(1f).verticalScroll(rememberScrollState()), 16.dp)
                    }
                }

                split != null -> {
                    Column {
                        photo(Modifier.height(with(px) { split.first.toDp() }).fillMaxWidth(), 0.dp)
                        Spacer(Modifier.height(with(px) { split.gap.toDp() }))
                        controls(Modifier.weight(1f).verticalScroll(rememberScrollState()), 24.dp)
                    }
                }

                // Two panes: photo on the left, controls on the right (390dp, at most half), bottom-aligned.
                beside -> {
                    Row {
                        photo(Modifier.weight(1f), 16.dp)
                        Box(Modifier.width(minOf(390.dp, width / 2)).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                            controls(Modifier.verticalScroll(rememberScrollState()), 16.dp)
                        }
                    }
                }

                // The canvas takes what the panel leaves; the panel scrolls only to keep the canvas minimum (spec 10절).
                else -> {
                    val cap = mochiControlsCap(maxHeight)
                    if (cap != null) {
                        Column {
                            photo(Modifier.weight(1f), 0.dp)
                            controls(Modifier.heightIn(max = cap).verticalScroll(rememberScrollState()), 24.dp)
                        }
                    } else {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            photo(Modifier.height(StatusRowHeight + CanvasMinHeight), 0.dp)
                            controls(Modifier, 24.dp)
                        }
                    }
                }
            }
        }
    }
}

/** `영역 미지정` or `영역 지정됨`, and in Paint mode `실행 취소` and `다시 실행` (Figma 676:128). */
@Composable
private fun StatusRow(
    state: MochiUiState,
    onIntent: (MochiIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().height(StatusRowHeight).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            stringResource(if (state.hasGrabbableMask) Res.string.mochi_area_set else Res.string.mochi_area_none),
            Modifier.weight(1f),
            style =
                TextStyle(
                    if (state.hasGrabbableMask) Color.White else IcecColors.MutedSlate,
                    16.sp,
                    FontWeight.SemiBold,
                    fontFamily = Pretendard(),
                ),
        )
        if (state.toolMode == MochiToolMode.Mask) {
            MochiIconButton(
                Res.drawable.ic_mochi_undo,
                Res.string.mochi_undo,
                { onIntent(MochiIntent.UndoMask) },
                enabled = state.canUndoMask,
            )
            MochiIconButton(
                Res.drawable.ic_mochi_redo,
                Res.string.mochi_redo,
                { onIntent(MochiIntent.RedoMask) },
                enabled = state.canRedoMask,
            )
        }
    }
}

/** Figma `Snackbar / Tone=Neutral` (645:777): a message with no action, read politely by screen readers. */
@Composable
internal fun NoticeSnackbar(
    notice: MochiNotice,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val message =
        when (notice) {
            MochiNotice.ImageLoadFailed -> Res.string.mochi_image_load_failed
            MochiNotice.FullyTransparentImage -> Res.string.mochi_no_opaque_area
            MochiNotice.PaintAreaFirst -> Res.string.mochi_paint_first
            MochiNotice.AutoFaceNoFace -> Res.string.mochi_face_none
            MochiNotice.AutoFaceFailed -> Res.string.mochi_face_failed
            MochiNotice.ElasticPullDone -> Res.string.mochi_accessibility_elastic_done
            MochiNotice.ElasticPullDoneReduced -> Res.string.mochi_accessibility_elastic_done_reduced
        }
    BasicText(
        stringResource(message),
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(SnackbarFill)
            .border(1.dp, IcecColors.Hairline, shape)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        style = TextStyle(Color.White, 14.sp, FontWeight.Medium, fontFamily = Pretendard(), lineHeight = 17.5.sp),
    )
}

/** The narrowest pane the tool row and the 48dp slider fit; the same value as the tool palette's. */
private val MinHingePane = 253.dp

private val StatusRowHeight = 48.dp

/** The least canvas height (Wiki ui-ux-spec 짧은 창 기준). */
private val CanvasMinHeight = 150.dp

/** The mode tabs (49dp with their line) and one tool row stay in view: 12 + 49 + 16 + 68. */
private val MinPanelScroll = 145.dp

/**
 * Spec 10절: the control panel's height cap under the flexible canvas in a one-column body [bodyHeight] high, or null
 * when the status row, the canvas minimum and the least panel scroll area do not all fit; then the whole body scrolls.
 * A panel of natural height P under the cap leaves `B - 48dp - P` to the canvas, so no scroll starts at `198dp + P`.
 */
internal fun mochiControlsCap(bodyHeight: Dp): Dp? =
    (bodyHeight - StatusRowHeight - CanvasMinHeight).takeIf { bodyHeight >= StatusRowHeight + CanvasMinHeight + MinPanelScroll }

private val SnackbarFill = Color(0xFF1C1C1C)

@Preview
@Composable
private fun MochiEditLoadingPreview() {
    MochiEditContent(MochiUiState(), null, null, emptyList(), {})
}

@Preview
@Composable
private fun MochiEditPaintPreview() {
    MochiEditContent(
        MochiUiState(
            imageLoaded = true,
            hasRawMask = true,
            hasGrabbableMask = true,
            canUndoMask = true,
        ),
        null,
        null,
        emptyList(),
        {
        },
    )
}

@Preview
@Composable
private fun MochiEditPullPreview() {
    MochiEditContent(
        MochiUiState(imageLoaded = true, hasGrabbableMask = true, toolMode = MochiToolMode.Deform),
        null,
        null,
        emptyList(),
        {},
    )
}

@Preview
@Composable
private fun MochiEditNoticePreview() {
    MochiEditContent(MochiUiState(imageLoaded = true), null, MochiNotice.PaintAreaFirst, emptyList(), {})
}

@Preview
@Composable
private fun NoticeSnackbarPreview() {
    NoticeSnackbar(MochiNotice.AutoFaceNoFace)
}

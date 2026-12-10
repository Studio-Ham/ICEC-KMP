package com.studioham.icec.feature.editor.mochi

import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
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
import com.studioham.icec.designsystem.GlassAction
import com.studioham.icec.designsystem.GlassSurface
import com.studioham.icec.designsystem.IcecColors
import com.studioham.icec.designsystem.NavigationButton
import com.studioham.icec.designsystem.NavigationIcon
import com.studioham.icec.designsystem.Pretendard
import com.studioham.icec.designsystem.hasSystemBack
import com.studioham.icec.designsystem.hingeSplit
import com.studioham.icec.designsystem.isLiquidGlassAvailable
import com.studioham.icec.designsystem.isSideBySide
import com.studioham.icec.designsystem.rememberZoomState
import com.studioham.icec.designsystem.separatingHinges
import com.studioham.icec.feature.editor.ExitDialog
import com.studioham.icec.feature.editor.mochi.recording.MochiRecordingController
import com.studioham.icec.feature.editor.mochi.recording.MochiRecordingElapsed
import com.studioham.icec.feature.editor.mochi.recording.MochiRecordingIssue
import com.studioham.icec.feature.editor.mochi.recording.MochiRecordingPhase
import com.studioham.icec.feature.editor.mochi.recording.MochiRecordingResult
import com.studioham.icec.feature.editor.mochi.recording.MochiRecordingTopBarAction
import com.studioham.icec.feature.editor.mochi.recording.message
import com.studioham.icec.feature.editor.mochi.recording.rememberMochiRecordingController
import com.studioham.icec.feature.editor.resources.Res
import com.studioham.icec.feature.editor.resources.back
import com.studioham.icec.feature.editor.resources.ic_back
import com.studioham.icec.feature.editor.resources.ic_mochi_redo
import com.studioham.icec.feature.editor.resources.ic_mochi_undo
import com.studioham.icec.feature.editor.resources.mochi_accessibility_elastic_done
import com.studioham.icec.feature.editor.resources.mochi_accessibility_elastic_done_reduced
import com.studioham.icec.feature.editor.resources.mochi_area_none
import com.studioham.icec.feature.editor.resources.mochi_area_set
import com.studioham.icec.feature.editor.resources.mochi_exit_body
import com.studioham.icec.feature.editor.resources.mochi_face_failed
import com.studioham.icec.feature.editor.resources.mochi_face_none
import com.studioham.icec.feature.editor.resources.mochi_image_load_failed
import com.studioham.icec.feature.editor.resources.mochi_no_opaque_area
import com.studioham.icec.feature.editor.resources.mochi_paint_first
import com.studioham.icec.feature.editor.resources.mochi_recording_discard_body
import com.studioham.icec.feature.editor.resources.mochi_recording_discard_leave
import com.studioham.icec.feature.editor.resources.mochi_recording_discard_stay
import com.studioham.icec.feature.editor.resources.mochi_recording_discard_title
import com.studioham.icec.feature.editor.resources.mochi_redo
import com.studioham.icec.feature.editor.resources.mochi_title
import com.studioham.icec.feature.editor.resources.mochi_undo
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.seconds

/**
 * Wiki 모찌 이미지 변형: paint an area of the photo, pull it, and let it spring back. In-app play only: nothing is
 * saved. Back asks first while an area is painted or a recording runs; [onExit] returns to the tool palette.
 */
@Composable
fun MochiEditScreen(
    viewModel: MochiEditViewModel,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    resultBanner: @Composable (visible: Boolean) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // One notice at a time; a new one, even the same text again, replaces it and restarts its 4 seconds.
    var notice by remember { mutableStateOf<ShownNotice?>(null) }
    // AC-23: the helper itself stops and deletes on Background and on disposal, then reports here.
    val recording = rememberMochiRecordingController { notice = ShownNotice(issue = it) }
    // Without the result, back asks the ViewModel, the same as the top back button. On the result (UX-059) an iOS swipe
    // does nothing, so only `닫기` closes it; the handler stays on so the swipe never falls through to the navigation host.
    // Android back works like `닫기`, but asks before it deletes an unsaved clip.
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = {
        when {
            // The exit dialog draws on top, even over a result that opened behind it: back answers the dialog first.
            state.exitDialog -> viewModel.onIntent(MochiIntent.KeepEditing)

            recording.preview == null -> recording.requestBack(viewModel::onIntent)

            hasSystemBack -> recording.requestClosePreview()
        }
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
    MochiEditContent(
        state,
        viewModel.simulation,
        notice?.notice,
        separatingHinges(),
        viewModel::onIntent,
        modifier,
        recording,
        notice?.issue,
        resultBanner,
    )
}

/** Top back and system back: the ViewModel opens the exit dialog for a painted area or an active recording. */
private fun MochiRecordingController?.requestBack(onIntent: (MochiIntent) -> Unit) {
    val phase = this?.phase
    val active = phase == MochiRecordingPhase.Preparing || phase == MochiRecordingPhase.Recording || phase == MochiRecordingPhase.Finalizing
    onIntent(MochiIntent.RequestBack(recordingActive = active))
}

/** The dialog's `나가기`: stop and delete any recording first, then exit to the palette. */
private fun MochiRecordingController?.confirmExit(onIntent: (MochiIntent) -> Unit) {
    this?.interrupt()
    onIntent(MochiIntent.ConfirmExit)
}

/** A notice no longer true for [state]: `PaintAreaFirst` once some area grabs (brush, face result, paint center). */
internal fun MochiNotice.outdatedBy(state: MochiUiState) = this == MochiNotice.PaintAreaFirst && state.hasGrabbableMask

/** A notice or a recording issue; identity, not equality, so the same message again restarts its timer. */
private class ShownNotice(
    val notice: MochiNotice? = null,
    val issue: MochiRecordingIssue? = null,
)

/**
 * The status row and the canvas, then the controls below, or beside on a wide window. A separating hinge puts them on
 * its two sides (Wiki ui-ux-spec Adaptive). With [recording] the top bar gets the recording action, the canvas records its
 * frames, and the result covers the editor. A [recordingIssue] shows in the notice place (Figma 727:886).
 */
@Composable
internal fun MochiEditContent(
    state: MochiUiState,
    simulation: MochiSimulationState?,
    notice: MochiNotice?,
    hinges: List<Rect>,
    onIntent: (MochiIntent) -> Unit,
    modifier: Modifier = Modifier,
    recording: MochiRecordingController? = null,
    recordingIssue: MochiRecordingIssue? = null,
    resultBanner: @Composable (visible: Boolean) -> Unit = {},
) {
    val beside = isSideBySide()
    // Hoisted so zoom survives switching layouts (rotation, window resize, hinge; AC-16).
    val zoom = rememberZoomState()
    // One owner for the mode panel's change, so the controls animate it and the canvas reads the same readiness:
    // a new pull or screen reader pull waits until the panel, and so the canvas size, has settled (AC-22).
    val panel = updateTransition(state.toolMode, label = "mochi panel")
    val pullReady = mochiPullReady(panel.currentState, panel.targetState, panel.isRunning)
    var area by remember { mutableStateOf(Rect.Zero) }
    // The status row's real height: large text makes it taller than 48dp, and the short-window cap must count that.
    var statusPx by remember { mutableIntStateOf(0) }
    val message = notice?.let(::noticeMessage) ?: recordingIssue?.message
    // [snackbarGap]: the Snackbar's bottom edge above the photo pane's, 16dp beside the controls and 0dp above them
    // (12dp above the mode tabs, Wiki ui-ux-spec 안내 Snackbar).
    val photo = @Composable { photoModifier: Modifier, snackbarGap: Dp ->
        Column(photoModifier) {
            StatusRow(state, onIntent, recording, Modifier.onSizeChanged { statusPx = it.height })
            Box(Modifier.weight(1f)) {
                MochiCanvas(state, simulation, zoom, onIntent, pullReady = pullReady, recording = recording)
                message?.let {
                    NoticeSnackbar(
                        it,
                        Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = snackbarGap),
                    )
                }
            }
        }
    }
    // The bottom padding: 24dp under a column, 16dp in a pane beside the photo (Wiki ui-ux-spec Adaptive).
    val controls = @Composable { controlsModifier: Modifier, bottom: Dp -> MochiControls(state, onIntent, controlsModifier, bottom, panel) }
    Box(modifier.fillMaxSize().background(Color.Black)) {
        Column(
            Modifier
                .fillMaxSize()
                // The dialog or the recording result covers the screen; screen readers must not reach the editor behind it.
                .then(if (state.exitDialog || recording?.preview != null) Modifier.clearAndSetSemantics {} else Modifier)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .background(Color.Black),
        ) {
            TopBar(state, onIntent, recording)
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
                        val status = maxOf(StatusRowHeight, with(px) { statusPx.toDp() })
                        val cap = mochiControlsCap(maxHeight, status)
                        if (cap != null) {
                            Column {
                                photo(Modifier.weight(1f), 0.dp)
                                controls(Modifier.heightIn(max = cap).verticalScroll(rememberScrollState()), 24.dp)
                            }
                        } else {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                photo(Modifier.height(status + CanvasMinHeight), 0.dp)
                                controls(Modifier, 24.dp)
                            }
                        }
                    }
                }
            }
        }
        recording?.let {
            MochiRecordingResult(
                it,
                simulation?.image?.let { image -> image.width.toFloat() / image.height },
                if (state.exitDialog || it.askingDiscard) Modifier.clearAndSetSemantics {} else Modifier,
                resultBanner,
            )
            if (it.askingDiscard) {
                ExitDialog(
                    it::confirmDiscard,
                    it::keepPreview,
                    Res.string.mochi_recording_discard_body,
                    Res.string.mochi_recording_discard_title,
                    Res.string.mochi_recording_discard_leave,
                    Res.string.mochi_recording_discard_stay,
                )
            }
        }
        // Last, so it stays on top when a finishing recording opens its result behind it.
        if (state.exitDialog) {
            ExitDialog({ recording.confirmExit(onIntent) }, { onIntent(MochiIntent.KeepEditing) }, Res.string.mochi_exit_body)
        }
    }
}

/**
 * The back button at the start and the recording action at the end (Figma 727:880). The title is centered on the whole
 * bar, whatever the two sides hold: it gets the width between twice the wider side, and large text wraps it.
 */
@Composable
private fun TopBar(
    state: MochiUiState,
    onIntent: (MochiIntent) -> Unit,
    recording: MochiRecordingController?,
    modifier: Modifier = Modifier,
) {
    Layout(
        {
            NavigationButton(
                { recording.requestBack(onIntent) },
                stringResource(Res.string.back),
                NavigationIcon.Back,
                Modifier.padding(start = 8.dp),
                useNativeGlass = !state.exitDialog && recording?.preview == null,
            ) { buttonModifier ->
                Image(
                    painterResource(Res.drawable.ic_back),
                    stringResource(Res.string.back),
                    buttonModifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { recording.requestBack(onIntent) }
                        .padding(12.dp),
                )
            }
            BasicText(
                stringResource(Res.string.mochi_title),
                Modifier.semantics { heading() },
                style = TextStyle(Color.White, 18.sp, FontWeight.Bold, fontFamily = Pretendard(), textAlign = TextAlign.Center),
            )
            Box(Modifier.padding(end = 8.dp)) {
                recording?.let {
                    MochiRecordingTopBarAction(it, state.imageLoaded, useNativeGlass = !state.exitDialog && it.preview == null)
                }
            }
        },
        modifier.fillMaxWidth().heightIn(min = 56.dp),
    ) { (backBox, titleBox, actionBox), constraints ->
        val width = constraints.maxWidth
        val loose = Constraints(maxWidth = width)
        val back = backBox.measure(loose)
        val action = actionBox.measure(loose)
        val side = maxOf(back.width, action.width) + TitleGap.roundToPx()
        val title = titleBox.measure(Constraints(maxWidth = (width - side * 2).coerceAtLeast(0)))
        val height = maxOf(constraints.minHeight, back.height, title.height, action.height)
        layout(width, height) {
            back.place(0, (height - back.height) / 2)
            title.place((width - title.width) / 2, (height - title.height) / 2)
            action.place(width - action.width, (height - action.height) / 2)
        }
    }
}

/**
 * `영역 미지정` or `영역 지정됨`, and in Paint mode `실행 취소` and `다시 실행` (Figma 727:813). Large text makes the row taller
 * instead of cutting it. The area label is as tall as its longest text, so a new area never moves the canvas. Pull mode
 * keeps no room for the Paint buttons, so a narrow window with large text gives the label the whole row; a mode change
 * resizes the canvas anyway (AC-22). While recording, `● 00:12` sits at the row's end (Figma 727:874), with a
 * fixed width from before capture until after it, so the canvas stays still while frames are captured.
 */
@Composable
private fun StatusRow(
    state: MochiUiState,
    onIntent: (MochiIntent) -> Unit,
    recording: MochiRecordingController?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = StatusRowHeight).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val area = TextStyle(Color.White, 16.sp, FontWeight.SemiBold, fontFamily = Pretendard())
            val set = stringResource(Res.string.mochi_area_set)
            val none = stringResource(Res.string.mochi_area_none)
            ReservedText(listOf(set, none), area) {
                BasicText(
                    if (state.hasGrabbableMask) set else none,
                    style = if (state.hasGrabbableMask) area else area.copy(color = IcecColors.MutedSlate),
                )
            }
        }
        recording?.let { MochiRecordingElapsed(it, Modifier.padding(horizontal = 8.dp)) }
        if (state.toolMode == MochiToolMode.Mask) {
            // iOS 26+ (Figma 854:4243): both buttons share one glass capsule.
            val undo = stringResource(Res.string.mochi_undo)
            val redo = stringResource(Res.string.mochi_redo)
            GlassSurface(
                listOf(
                    GlassAction(undo, state.canUndoMask) { onIntent(MochiIntent.UndoMask) },
                    GlassAction(redo, state.canRedoMask) { onIntent(MochiIntent.RedoMask) },
                ),
                useNativeGlass = !state.exitDialog && recording?.preview == null,
                // ICEC-Design 2026-12-06: a 78.4 x 40 glass capsule inside the two 48dp buttons.
                glassInset = HistoryGlassInset,
            ) {
                Row {
                    MochiIconButton(
                        Res.drawable.ic_mochi_undo,
                        Res.string.mochi_undo,
                        { onIntent(MochiIntent.UndoMask) },
                        enabled = state.canUndoMask,
                        iconSize = if (isLiquidGlassAvailable) GlassIconSize else 24.dp,
                    )
                    MochiIconButton(
                        Res.drawable.ic_mochi_redo,
                        Res.string.mochi_redo,
                        { onIntent(MochiIntent.RedoMask) },
                        enabled = state.canRedoMask,
                        iconSize = if (isLiquidGlassAvailable) GlassIconSize else 24.dp,
                    )
                }
            }
        }
    }
}

/** [content] over the [variants] drawn invisible and hidden from screen readers, so it is as tall as the tallest. */
@Composable
private fun ReservedText(
    variants: List<String>,
    style: TextStyle,
    content: @Composable () -> Unit,
) {
    Box {
        variants.forEach { BasicText(it, Modifier.alpha(0f).clearAndSetSemantics {}, style = style) }
        content()
    }
}

/** Figma `Snackbar / Tone=Neutral` (751:3096): a message with no action, read politely by screen readers. */
@Composable
internal fun NoticeSnackbar(
    message: StringResource,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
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

private fun noticeMessage(notice: MochiNotice): StringResource =
    when (notice) {
        MochiNotice.ImageLoadFailed -> Res.string.mochi_image_load_failed
        MochiNotice.FullyTransparentImage -> Res.string.mochi_no_opaque_area
        MochiNotice.PaintAreaFirst -> Res.string.mochi_paint_first
        MochiNotice.AutoFaceNoFace -> Res.string.mochi_face_none
        MochiNotice.AutoFaceFailed -> Res.string.mochi_face_failed
        MochiNotice.ElasticPullDone -> Res.string.mochi_accessibility_elastic_done
        MochiNotice.ElasticPullDoneReduced -> Res.string.mochi_accessibility_elastic_done_reduced
    }

/** The narrowest pane the tool row and the 48dp slider fit; the same value as the tool preview's hinge pane. */
private val MinHingePane = 253.dp

private val StatusRowHeight = 48.dp

/** The undo and redo icons in the iOS glass capsule; 24dp read too large on glass (2026-12-05 TestFlight review). */
private val GlassIconSize = 16.dp

/** Insets of the undo-redo glass in its 96 x 48dp row: 78.4 x 40dp visible (ICEC-Design 2026-12-06). */
private val HistoryGlassInset = DpSize(8.8.dp, 4.dp)

/** The least room between the title and either side of the top bar. */
private val TitleGap = 8.dp

/** The least canvas height (Wiki ui-ux-spec 짧은 창 기준). */
private val CanvasMinHeight = 150.dp

/** The mode tabs (49dp with their line) and one tool row stay in view: 12 + 49 + 16 + 68. */
private val MinPanelScroll = 145.dp

/**
 * Spec 10절: the control panel's height cap under the flexible canvas in a one-column body [bodyHeight] high, or null
 * when the status row ([statusHeight], 48dp unless large text makes it taller), the canvas minimum and the least panel
 * scroll area do not all fit; then the whole body scrolls. A panel of natural height P under the cap leaves
 * `B - 48dp - P` to the canvas, so no scroll starts at `198dp + P`.
 */
internal fun mochiControlsCap(
    bodyHeight: Dp,
    statusHeight: Dp = StatusRowHeight,
): Dp? = (bodyHeight - statusHeight - CanvasMinHeight).takeIf { bodyHeight >= statusHeight + CanvasMinHeight + MinPanelScroll }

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
private fun MochiEditExitDialogPreview() {
    MochiEditContent(MochiUiState(imageLoaded = true, hasRawMask = true, exitDialog = true), null, null, emptyList(), {})
}

@Preview
@Composable
private fun NoticeSnackbarPreview() {
    NoticeSnackbar(noticeMessage(MochiNotice.AutoFaceNoFace))
}

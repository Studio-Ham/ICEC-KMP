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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import com.studioham.icec.feature.editor.ExitDialog
import com.studioham.icec.feature.editor.SaveError
import com.studioham.icec.feature.editor.SaveErrorSnackbar
import com.studioham.icec.feature.editor.Saving
import com.studioham.icec.feature.editor.resources.Res
import com.studioham.icec.feature.editor.resources.mochi_downscale_notice
import com.studioham.icec.feature.editor.resources.mochi_exit_body
import com.studioham.icec.feature.editor.resources.mochi_face_failed
import com.studioham.icec.feature.editor.resources.mochi_face_none
import com.studioham.icec.feature.editor.resources.mochi_full_area
import com.studioham.icec.feature.editor.resources.mochi_image_load_failed
import com.studioham.icec.feature.editor.resources.mochi_no_opaque_area
import com.studioham.icec.feature.editor.resources.mochi_point_limit
import com.studioham.icec.feature.editor.resources.mochi_selected_area
import com.studioham.icec.feature.editor.resources.mochi_title
import com.studioham.icec.feature.editor.resources.mochi_transparency_notice
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.seconds

/**
 * Wiki 모찌 이미지 변형: drag the photo into a soft deformation and save it as a new photo. [onExit] returns to the
 * tool palette, [onSaved] gets the new photo's id, and [onOpenAppSettings] opens the system settings for a missing
 * save permission.
 */
@Composable
fun MochiEditScreen(
    viewModel: MochiEditViewModel,
    onExit: () -> Unit,
    onSaved: (String) -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    // One notice at a time; a new one, even the same text again, replaces it and restarts its 4 seconds (D6).
    var notice by remember { mutableStateOf<ShownNotice?>(null) }
    // D6: a notice hidden by the exit dialog or saving never comes back, and one that arrives hidden never shows.
    val hidden = state.showExitDialog || state.saving
    val hiddenNow by rememberUpdatedState(hidden)
    LaunchedEffect(hidden) { if (hidden) notice = null }
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = {
        viewModel.onIntent(MochiIntent.RequestBack)
    })
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        // A save that ends in the background waits in the channel and opens Result on return (spec 8절).
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.effects.collect {
                when (it) {
                    is MochiEffect.Saved -> {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onSaved(it.savedPhotoId)
                    }

                    MochiEffect.ExitToPalette -> {
                        onExit()
                    }

                    MochiEffect.OpenAppSettings -> {
                        onOpenAppSettings()
                    }

                    is MochiEffect.ShowNotice -> {
                        if (!hiddenNow) notice = ShownNotice(it.notice)
                    }
                }
            }
        }
    }
    // AC-16: the background stops the frame loop and cancels an unfinished gesture.
    LifecycleResumeEffect(viewModel) {
        viewModel.onIntent(MochiIntent.OnForeground)
        onPauseOrDispose { viewModel.onIntent(MochiIntent.OnBackground) }
    }
    // D13: the system Reduce Motion setting zeroes the motion scale on both platforms.
    val motionScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val reduceMotion = (motionScale?.scaleFactor ?: 1f) == 0f
    LaunchedEffect(reduceMotion) { viewModel.onIntent(MochiIntent.UpdateReduceMotion(reduceMotion)) }
    if (state.saveError != null) {
        // Keyed by the failure count too, so a retry that fails again at once gets its own 4 seconds.
        LaunchedEffect(state.saveError, state.saveFailures) {
            delay(4.seconds)
            viewModel.onIntent(MochiIntent.DismissSaveError)
        }
    }
    notice?.let {
        LaunchedEffect(it) {
            delay(4.seconds)
            notice = null
        }
    }
    MochiEditContent(state, viewModel.simulation, notice?.notice, separatingHinges(), viewModel::onIntent, modifier)
}

/** A notice event; identity, not equality, so the same notice again restarts its timer. */
private class ShownNotice(
    val notice: MochiNotice,
)

/**
 * Figma 651:387 · 651:454: the area label and photo, then the controls below, or beside on a wide window. A separating
 * hinge puts the photo and the controls on its two sides (Wiki 적응형 배치).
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
    // Hoisted so zoom survives switching layouts (rotation, window resize, hinge; AC-20).
    val zoom = rememberZoomState()
    var area by remember { mutableStateOf(Rect.Zero) }
    val photo = @Composable { photoModifier: Modifier ->
        Column(photoModifier) {
            AreaLabel(state.hasCustomMask)
            MochiCanvas(state, simulation, zoom, onIntent, Modifier.weight(1f))
        }
    }
    Box(modifier.fillMaxSize().background(Color.Black)) {
        // ponytail: Modifier.blur needs Android 12+; older Android shows the saving overlay without blur.
        Column(
            Modifier
                .fillMaxSize()
                .then(if (state.saving) Modifier.blur(4.dp) else Modifier)
                // The dialogs cover the screen; screen readers must not reach the controls behind them.
                .then(if (state.saving || state.showExitDialog) Modifier.clearAndSetSemantics {} else Modifier)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            BackTopBar(Res.string.mochi_title, { onIntent(MochiIntent.RequestBack) })
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { area = it.boundsInWindow() }) {
                val px = LocalDensity.current
                val width = maxWidth
                val height = maxHeight
                val split = hingeSplit(area, hinges, with(px) { MinHingePane.toPx() })
                val windowHeight =
                    with(px) {
                        LocalWindowInfo.current.containerSize.height
                            .toDp()
                    }
                val roomy = mochiRoomy(windowHeight)
                when {
                    split?.vertical == true -> {
                        Row {
                            photo(Modifier.width(with(px) { split.first.toDp() }).fillMaxHeight())
                            Spacer(Modifier.width(with(px) { split.gap.toDp() }))
                            MochiControls(state, onIntent, Modifier.weight(1f), roomy)
                        }
                    }

                    split != null -> {
                        Column {
                            photo(Modifier.height(with(px) { split.first.toDp() }).fillMaxWidth())
                            Spacer(Modifier.height(with(px) { split.gap.toDp() }))
                            MochiControls(state, onIntent, Modifier.weight(1f), roomy)
                        }
                    }

                    // BasicEdit's two panes: photo on the left, controls on the right (390dp, at most half the width).
                    beside -> {
                        Row {
                            photo(Modifier.weight(1f))
                            Box(Modifier.width(minOf(390.dp, width / 2)).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                                MochiControls(state, onIntent, roomy = roomy)
                            }
                        }
                    }

                    // The photo takes the height the controls leave; the controls scroll only to keep the photo's minimum.
                    else -> {
                        val cap = mochiControlsCap(height)
                        if (cap != null) {
                            Column {
                                photo(Modifier.weight(1f))
                                MochiControls(state, onIntent, Modifier.heightIn(max = cap), roomy)
                            }
                        } else {
                            // N03: too short for the photo minimum, the save button and a scroll strip: one column scrolls.
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                photo(Modifier.height(PhotoMinHeight))
                                MochiControls(state, onIntent, roomy = roomy)
                            }
                        }
                    }
                }
            }
        }
        // D6: hidden behind the exit dialog and saving, so neither touch nor a screen reader acts from under them. A
        // hidden notice is dropped; a save error keeps running its 4 seconds. One Snackbar at a time: an error first.
        if (!state.showExitDialog && !state.saving) {
            val bottom = Modifier.align(Alignment.BottomCenter)
            val error = state.saveError
            when {
                error != null -> {
                    SaveErrorSnackbar(
                        error,
                        { onIntent(if (error == SaveError.NoPermission) MochiIntent.OpenPermissionSettings else MochiIntent.RetrySave) },
                        bottom,
                    )
                }

                notice != null -> {
                    NoticeSnackbar(notice, bottom)
                }
            }
        }
        if (state.showExitDialog) {
            ExitDialog({ onIntent(MochiIntent.ConfirmExit) }, { onIntent(MochiIntent.DismissExitDialog) }, Res.string.mochi_exit_body)
        }
        if (state.saving) Saving()
    }
}

/** `전체 영역` or `선택 영역` above the photo (Figma 651:389). */
@Composable
private fun AreaLabel(
    hasCustomMask: Boolean,
    modifier: Modifier = Modifier,
) {
    BasicText(
        stringResource(if (hasCustomMask) Res.string.mochi_selected_area else Res.string.mochi_full_area),
        modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp),
        style = TextStyle(Color.White, 16.sp, FontWeight.SemiBold, fontFamily = Pretendard()),
    )
}

/** Figma `Snackbar / Tone=Neutral` (645:777): a message with no action, placed like [SaveErrorSnackbar]. */
@Composable
internal fun NoticeSnackbar(
    notice: MochiNotice,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val message =
        when (notice) {
            MochiNotice.TransparentBackgroundWhite -> Res.string.mochi_transparency_notice
            MochiNotice.FullyTransparentImage -> Res.string.mochi_no_opaque_area
            MochiNotice.WillDownscaleOnSave -> Res.string.mochi_downscale_notice
            MochiNotice.ImageLoadFailed -> Res.string.mochi_image_load_failed
            MochiNotice.MaxPinnedPointsReached -> Res.string.mochi_point_limit
            MochiNotice.AutoFaceNoFace -> Res.string.mochi_face_none
            MochiNotice.AutoFaceFailed -> Res.string.mochi_face_failed
        }
    BasicText(
        stringResource(message),
        modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(start = 16.dp, end = 16.dp, bottom = 92.dp)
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

/** The narrowest pane the tool rows and the 48dp sliders fit: the tool palette's hinge pane (spec 도구 팔레트와 힌지). */
private val MinHingePane = 253.dp

/** The area label, the canvas padding and about 80dp of photo. */
private val PhotoMinHeight = 150.dp

/** The approved window height from which the panel keeps the Figma gap above `저장`. */
private val RoomyHeight = 828.dp

/** `저장` with its 16dp and 24dp padding. */
private val SaveBlockHeight = 96.dp

/** One row of tools: the least scroll strip worth pinning `저장` under. */
private val MinScrollHeight = 68.dp

/**
 * N03: the controls' height cap under the flexible photo in a portrait column of [areaHeight], or null when the photo
 * minimum, the full `저장` and a scroll strip do not all fit. Then the whole column scrolls. Priority: `저장`, then
 * the controls, then the photo.
 */
internal fun mochiControlsCap(areaHeight: Dp): Dp? = (areaHeight - PhotoMinHeight).takeIf(::mochiPinsSave)

/** N03: whether controls of [height] pin `저장` under their scrolling strip; else `저장` scrolls with them. */
internal fun mochiPinsSave(height: Dp): Boolean = height >= SaveBlockHeight + MinScrollHeight

/** N04: whether a window of [windowHeight] keeps the Figma gap above `저장`. */
internal fun mochiRoomy(windowHeight: Dp): Boolean = windowHeight >= RoomyHeight

private val SnackbarFill = Color(0xFF1C1C1C)

@Preview
@Composable
private fun MochiEditLoadingPreview() {
    MochiEditContent(MochiUiState(), null, null, emptyList(), {})
}

@Preview
@Composable
private fun MochiEditMaskPreview() {
    MochiEditContent(MochiUiState(toolMode = MochiToolMode.Mask, hasCustomMask = true), null, MochiNotice.AutoFaceNoFace, emptyList(), {})
}

@Preview
@Composable
private fun MochiEditExitDialogPreview() {
    MochiEditContent(MochiUiState(pinnedPointCount = 1, showExitDialog = true), null, null, emptyList(), {})
}

@Preview
@Composable
private fun MochiEditSavingPreview() {
    MochiEditContent(MochiUiState(pinnedPointCount = 1, saving = true), null, null, emptyList(), {})
}

@Preview
@Composable
private fun NoticeSnackbarPreview() {
    NoticeSnackbar(MochiNotice.MaxPinnedPointsReached)
}

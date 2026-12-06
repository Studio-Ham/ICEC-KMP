package com.studioham.icec.feature.editor

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.studioham.icec.designsystem.GlassSurface
import com.studioham.icec.designsystem.IcecColors
import com.studioham.icec.designsystem.NavigationButton
import com.studioham.icec.designsystem.NavigationIcon
import com.studioham.icec.designsystem.Pretendard
import com.studioham.icec.designsystem.SystemConfirmDialog
import com.studioham.icec.designsystem.ZoomState
import com.studioham.icec.designsystem.fitRect
import com.studioham.icec.designsystem.isLiquidGlassAvailable
import com.studioham.icec.designsystem.isTwoPane
import com.studioham.icec.designsystem.rememberZoomState
import com.studioham.icec.designsystem.zoomable
import com.studioham.icec.face.FaceBounds
import com.studioham.icec.feature.editor.resources.Res
import com.studioham.icec.feature.editor.resources.back
import com.studioham.icec.feature.editor.resources.editor_action_retry
import com.studioham.icec.feature.editor.resources.editor_action_settings
import com.studioham.icec.feature.editor.resources.editor_clear_all
import com.studioham.icec.feature.editor.resources.editor_counter
import com.studioham.icec.feature.editor.resources.editor_counter_label
import com.studioham.icec.feature.editor.resources.editor_detected_faces
import com.studioham.icec.feature.editor.resources.editor_error_failed
import com.studioham.icec.feature.editor.resources.editor_error_no_space
import com.studioham.icec.feature.editor.resources.editor_error_permission
import com.studioham.icec.feature.editor.resources.editor_exit_body
import com.studioham.icec.feature.editor.resources.editor_exit_leave
import com.studioham.icec.feature.editor.resources.editor_exit_stay
import com.studioham.icec.feature.editor.resources.editor_exit_title
import com.studioham.icec.feature.editor.resources.editor_face
import com.studioham.icec.feature.editor.resources.editor_save
import com.studioham.icec.feature.editor.resources.editor_saving_title
import com.studioham.icec.feature.editor.resources.editor_select_all
import com.studioham.icec.feature.editor.resources.ic_arrow_back
import com.studioham.icec.feature.editor.resources.ic_check
import com.studioham.icec.feature.editor.resources.ic_error
import com.studioham.icec.feature.editor.resources.ic_lock
import com.studioham.icec.feature.editor.resources.ic_retry_small
import com.studioham.icec.feature.editor.resources.ic_warning
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.seconds

/** [onExit] leaves the editor after the user confirms (`나가기`). [onSaved] gets the new photo's id. */
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onExit: () -> Unit,
    onSaved: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = viewModel::onBack)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect {
            if (it is EditorEffect.Saved) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onSaved(it.photoId)
            }
        }
    }
    if (state.saveError != null) {
        // Keyed by the failure count too, so a retry that fails again at once gets its own 4 seconds.
        LaunchedEffect(state.saveError, state.saveFailures) {
            delay(4.seconds)
            viewModel.onSaveErrorDismiss()
        }
    }
    EditorContent(
        state,
        EditorActions(
            { index ->
                haptic.performHapticFeedback(if (index in state.selected) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                viewModel.onFaceClick(index)
            },
            viewModel::onSelectAllClick,
            viewModel::onBack,
            viewModel::onKeepEditing,
            onExit,
            viewModel::onSaveClick,
            viewModel::onSaveErrorAction,
        ),
        modifier,
    )
}

internal class EditorActions(
    val onFaceClick: (Int) -> Unit = {},
    val onSelectAllClick: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onKeepEditing: () -> Unit = {},
    val onExit: () -> Unit = {},
    val onSaveClick: () -> Unit = {},
    val onSaveErrorAction: () -> Unit = {},
)

/** Figma `[승인] 화면 4: 모자이크 편집 코어` (316:3606), 0 selected (316:4197), exit dialog (316:4294). */
@Composable
internal fun EditorContent(
    state: EditorState,
    actions: EditorActions,
    modifier: Modifier = Modifier,
) {
    // Hoisted so zoom and scroll survive switching between the one- and two-pane trees (rotation, window resize).
    val zoom = rememberZoomState()
    val rowState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val twoPane = isTwoPane()
    // UX-058 (Figma 316:3747): the save failure floats at the bottom of the photo, 8dp above the face list. Hidden
    // behind the exit dialog, so neither touch nor a screen reader can retry from under it; its 4 seconds still run.
    val photo: @Composable (Modifier) -> Unit = { photoModifier ->
        Box(photoModifier) {
            Photo(state, zoom, actions.onFaceClick, Modifier.fillMaxSize().padding(16.dp))
            state.saveError
                ?.takeUnless { state.exitDialog }
                ?.let { SaveErrorSnackbar(it, actions.onSaveErrorAction, Modifier.align(Alignment.BottomCenter)) }
        }
    }
    Box(modifier.fillMaxSize().background(Color.Black)) {
        // ponytail: Modifier.blur needs Android 12+; older Android shows the saving overlay without blur.
        Column(
            Modifier
                .fillMaxSize()
                .then(if (state.saving) Modifier.blur(4.dp) else Modifier)
                // The dialogs cover the screen; screen readers must not reach the controls behind them.
                .then(if (state.saving || state.exitDialog) Modifier.clearAndSetSemantics {} else Modifier)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            TopBar(state.faces.size, state.selected.size, actions.onBack, useNativeGlass = !state.saving && !state.exitDialog)
            if (twoPane) {
                // #34: photo on the left, controls on the right (320–360dp).
                Row(Modifier.weight(1f)) {
                    photo(Modifier.weight(1f))
                    Column(Modifier.width(340.dp).fillMaxHeight()) {
                        FaceList(
                            state,
                            actions.onFaceClick,
                            actions.onSelectAllClick,
                            rowState,
                            gridState,
                            grid = true,
                            Modifier.weight(1f),
                        )
                        SaveButton(enabled = state.canSave, actions.onSaveClick)
                    }
                }
            } else {
                photo(Modifier.weight(1f))
                FaceList(state, actions.onFaceClick, actions.onSelectAllClick, rowState, gridState, grid = false)
                SaveButton(enabled = state.canSave, actions.onSaveClick)
            }
        }
        if (state.exitDialog) ExitDialog(actions.onExit, actions.onKeepEditing)
        if (state.saving) Saving()
    }
}

@Composable
private fun TopBar(
    detected: Int,
    selected: Int,
    onBack: () -> Unit,
    useNativeGlass: Boolean,
) {
    // iOS 26+ (Figma 854:3364): no bar fill or hairline; the counter floats in a glass capsule.
    val glass = isLiquidGlassAvailable
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 57.dp)
            .then(if (glass) Modifier else Modifier.background(BarFill))
            .padding(bottom = 1.dp),
    ) {
        NavigationButton(
            onBack,
            stringResource(Res.string.back),
            NavigationIcon.BackArrow,
            Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
            useNativeGlass,
        ) { buttonModifier ->
            Image(
                painterResource(Res.drawable.ic_arrow_back),
                stringResource(Res.string.back),
                buttonModifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onBack)
                    .padding(16.dp),
            )
        }
        val counter = stringResource(Res.string.editor_counter, detected, selected)
        val label = stringResource(Res.string.editor_counter_label, detected, selected)
        val styledLabel =
            buildAnnotatedString {
                append(label)
                val detectedDigits = detected.toString()
                val selectedDigits = selected.toString()
                val detectedStart = label.indexOf(detectedDigits)
                val selectedStart = label.lastIndexOf(selectedDigits)
                val separator = label.indexOf('·')
                addStyle(SpanStyle(fontWeight = FontWeight.Bold), detectedStart, detectedStart + detectedDigits.length)
                addStyle(SpanStyle(color = Color(0xFF444444)), separator, separator + 1)
                addStyle(
                    SpanStyle(color = IcecColors.NeonLime, fontWeight = FontWeight.Bold),
                    selectedStart,
                    selectedStart + selectedDigits.length,
                )
            }
        GlassSurface(emptyList(), Modifier.align(Alignment.Center).padding(horizontal = 56.dp), useNativeGlass) {
            BasicText(
                styledLabel,
                Modifier
                    .then(if (glass) Modifier.padding(horizontal = 14.dp, vertical = 10.5.dp) else Modifier)
                    .clearAndSetSemantics { contentDescription = counter },
                style = CounterStyle.copy(textAlign = TextAlign.Center),
            )
        }
        if (!glass) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(1.dp)
                    .offset(y = 1.dp)
                    .background(IcecColors.Hairline),
            )
        }
    }
}

/** The photo fitted in the viewport with face guides. Selected faces show the mosaic preview immediately. */
@Composable
private fun Photo(
    state: EditorState,
    zoom: ZoomState,
    onFaceClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val image = state.image
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (image == null) return@Box
        val pixels = remember(image, state.faces) { state.faces.map { it.toPixels(image.width, image.height) } }
        val blocks = remember(image, pixels) { pixels.map { image.mosaicBlocks(it) } }
        val check = painterResource(Res.drawable.ic_check)
        val imageSize = Size(image.width.toFloat(), image.height.toFloat())
        val shape = RoundedCornerShape(12.dp)
        Canvas(
            // Pinch and drag zoom (#25); a short tap still selects a face at any zoom.
            Modifier
                .aspectRatio(imageSize.width / imageSize.height)
                .clip(shape)
                .border(1.dp, IcecColors.Hairline, shape)
                .zoomable(zoom) { fitRect(imageSize, it) }
                .pointerInput(pixels, image) {
                    detectTapGestures { tap ->
                        val viewport = Size(size.width.toFloat(), size.height.toFloat())
                        val fit = zoom.photoRect(imageSize, viewport)
                        // Smallest box wins when boxes overlap, so a small face inside a big one stays reachable.
                        pixels.indices
                            .filter { fit.map(pixels[it], image.width).contains(tap) }
                            .minByOrNull { pixels[it].width * pixels[it].height }
                            ?.let(onFaceClick)
                    }
                },
        ) {
            val fit = zoom.photoRect(imageSize, size)
            drawImage(
                image,
                dstOffset = IntOffset(fit.left.toInt(), fit.top.toInt()),
                dstSize = IntSize(fit.width.toInt(), fit.height.toInt()),
            )
            pixels.forEachIndexed { index, face ->
                val box = fit.map(face, image.width)
                val radius = CornerRadius(6.dp.toPx())
                if (index in state.selected) {
                    drawImage(
                        blocks[index],
                        dstOffset = IntOffset(box.left.toInt(), box.top.toInt()),
                        dstSize = IntSize(box.width.toInt(), box.height.toInt()),
                        filterQuality = FilterQuality.None,
                    )
                    drawRoundRect(IcecColors.NeonLime, box.topLeft, box.size, radius, Stroke(2.dp.toPx()))
                    val badge = Offset(box.right, box.top)
                    drawCircle(IcecColors.NeonLime, 10.dp.toPx(), badge)
                    translate(badge.x - check.intrinsicSize.width / 2, badge.y - check.intrinsicSize.height / 2) {
                        with(check) { draw(intrinsicSize) }
                    }
                } else {
                    drawRoundRect(GuideBlue, box.topLeft, box.size, radius, Stroke(1.dp.toPx()))
                }
            }
        }
    }
}

/** One row under the photo, or with [grid] a vertical grid in the two-pane side panel (#34). */
@Composable
private fun FaceList(
    state: EditorState,
    onFaceClick: (Int) -> Unit,
    onSelectAllClick: () -> Unit,
    rowState: LazyListState,
    gridState: LazyGridState,
    grid: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            BasicText(
                stringResource(Res.string.editor_detected_faces),
                style =
                    TextStyle(
                        Color.White.copy(alpha = 0.9f),
                        12.sp,
                        FontWeight.Medium,
                        fontFamily = Pretendard(),
                        letterSpacing = 0.3.sp,
                        lineHeight = 20.sp,
                    ),
            )
            SelectAllButton(clear = state.selected.isNotEmpty(), onSelectAllClick)
        }
        val image = state.image
        if (grid) {
            LazyVerticalGrid(
                GridCells.FixedSize(84.dp),
                Modifier.fillMaxWidth().weight(1f),
                gridState,
                PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                itemsIndexed(state.faces) { index, face ->
                    FaceItem(index, face, image, selected = index in state.selected) { onFaceClick(index) }
                }
            }
        } else {
            LazyRow(
                Modifier.fillMaxWidth().height(108.dp),
                rowState,
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(state.faces) { index, face ->
                    FaceItem(index, face, image, selected = index in state.selected) { onFaceClick(index) }
                }
            }
        }
    }
}

@Composable
private fun SelectAllButton(
    clear: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(role = Role.Button, interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            stringResource(if (clear) Res.string.editor_clear_all else Res.string.editor_select_all),
            Modifier.padding(horizontal = 13.dp),
            style = TextStyle(IcecColors.NeonLime, 12.sp, FontWeight.Bold, fontFamily = Pretendard(), lineHeight = 12.sp),
        )
    }
}

/** UX-041: each item shows the face cropped from the photo. */
@Composable
private fun FaceItem(
    index: Int,
    face: FaceBounds,
    image: ImageBitmap?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val label = stringResource(Res.string.editor_face, index + 1)
    Box(Modifier.size(84.dp)) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(ItemFill)
                .border(if (selected) 2.dp else 1.dp, if (selected) IcecColors.NeonLime else GuideBlue, shape)
                .semantics {
                    contentDescription = label
                    this.selected = selected
                }.clickable(role = Role.Checkbox, onClick = onClick),
        ) {
            if (image != null) {
                val crop = remember(image, face) { faceCrop(face.toPixels(image.width, image.height), image.width, image.height) }
                Canvas(Modifier.fillMaxSize().padding(if (selected) 2.dp else 1.dp).clip(RoundedCornerShape(14.dp))) {
                    drawImage(
                        image,
                        IntOffset(crop.left, crop.top),
                        IntSize(crop.width, crop.height),
                        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                    )
                }
            }
        }
        if (selected) CheckBadge(Modifier.align(Alignment.TopEnd).offset(6.dp, (-6).dp))
    }
}

@Composable
private fun CheckBadge(modifier: Modifier = Modifier) {
    Box(modifier.size(20.dp).clip(CircleShape).background(IcecColors.NeonLime), contentAlignment = Alignment.Center) {
        Image(painterResource(Res.drawable.ic_check), null)
    }
}

/** UX-039: disabled with no selection. Basic edit reuses it with its own [label]. */
@Composable
internal fun SaveButton(
    enabled: Boolean,
    onClick: () -> Unit,
    label: StringResource = Res.string.editor_save,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp)
            .heightIn(min = 56.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(12.dp))
            .background(IcecColors.NeonLime)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            stringResource(label),
            style = TextStyle(Color.Black, 16.sp, FontWeight.Bold, fontFamily = Pretendard(), lineHeight = 24.sp),
        )
    }
}

/**
 * Figma `[승인] 화면 4-Dialog: 편집 중 이탈 확인` (316:4294). Basic edit passes its own [body]; the Mochi recording result
 * passes its own text to ask before it deletes the clip (UX-059, Figma 902:2231).
 */
@Composable
internal fun BoxScope.ExitDialog(
    onLeave: () -> Unit,
    onStay: () -> Unit,
    body: StringResource = Res.string.editor_exit_body,
    title: StringResource = Res.string.editor_exit_title,
    leave: StringResource = Res.string.editor_exit_leave,
    stay: StringResource = Res.string.editor_exit_stay,
) {
    // UX-057: iOS 26 asks with the system alert, same title, body and actions; `나가기` is the destructive one.
    if (isLiquidGlassAvailable) {
        SystemConfirmDialog(
            stringResource(title),
            stringResource(body),
            stringResource(leave),
            stringResource(stay),
            onLeave,
            onStay,
        )
        return
    }
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .matchParentSize()
            .background(Color.Black.copy(alpha = 0.75f))
            .pointerInput(Unit) {
                detectTapGestures { }
            }.padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(
                    max = 342.dp,
                ).fillMaxWidth()
                .clip(shape)
                .background(ViewportFill)
                .border(1.dp, IcecColors.Hairline, shape)
                .padding(25.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(painterResource(Res.drawable.ic_warning), null)
            BasicText(
                stringResource(title),
                Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() },
                style =
                    TextStyle(
                        Color.White,
                        18.sp,
                        FontWeight.Bold,
                        fontFamily = Pretendard(),
                        letterSpacing = (-0.45).sp,
                        lineHeight = 27.sp,
                        textAlign = TextAlign.Center,
                    ),
            )
            BasicText(
                stringResource(body),
                Modifier.padding(bottom = 24.dp),
                style =
                    TextStyle(
                        IcecColors.MutedSlate,
                        14.sp,
                        fontFamily = Pretendard(),
                        lineHeight = 19.6.sp,
                        textAlign = TextAlign.Center,
                    ),
            )
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                DialogButton(
                    stringResource(leave),
                    IcecColors.AlertRedStrong,
                    SecondaryFill,
                    SecondaryStroke,
                    onLeave,
                    Modifier.weight(1f),
                )
                DialogButton(
                    stringResource(stay),
                    Color.Black,
                    IcecColors.NeonLime,
                    null,
                    onStay,
                    Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DialogButton(
    label: String,
    text: Color,
    fill: Color,
    stroke: Color?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(fill)
            .then(if (stroke != null) Modifier.border(1.dp, stroke, shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = TextStyle(text, 15.sp, FontWeight.Bold, fontFamily = Pretendard(), lineHeight = 22.5.sp))
    }
}

/** Figma `[승인] 화면 4-Dialog: 저장 중 로딩 다이얼로그` (335:2). Blocks every input while saving (UX-014). */
@Composable
internal fun BoxScope.Saving() {
    Column(
        Modifier
            .matchParentSize()
            .background(Color.Black.copy(alpha = 0.7f))
            .pointerInput(Unit) { detectTapGestures { } }
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        Arrangement.Center,
        Alignment.CenterHorizontally,
    ) {
        val angle by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)))
        Canvas(Modifier.size(48.dp)) {
            val stroke = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round)
            val inset = 6.dp.toPx()
            val arc = Size(size.width - 2 * inset, size.height - 2 * inset)
            drawArc(IcecColors.Hairline, 0f, 360f, false, Offset(inset, inset), arc, style = stroke)
            drawArc(IcecColors.NeonLime, angle - 90f, 90f, false, Offset(inset, inset), arc, style = stroke)
        }
        BasicText(
            stringResource(Res.string.editor_saving_title),
            Modifier.padding(top = 16.dp).semantics { heading() },
            style = TextStyle(Color.White, 18.sp, FontWeight.Bold, fontFamily = Pretendard(), lineHeight = 25.sp),
        )
    }
}

/** Figma Editor Snackbar cases 2–4 (316:4050, 316:3747, 316:3897); the caller puts it at the bottom of the photo (UX-058). */
@Composable
internal fun SaveErrorSnackbar(
    error: SaveError,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (message, action) =
        when (error) {
            SaveError.NoSpace -> Res.string.editor_error_no_space to null
            SaveError.NoPermission -> Res.string.editor_error_permission to (Res.drawable.ic_lock to Res.string.editor_action_settings)
            SaveError.Failed -> Res.string.editor_error_failed to (Res.drawable.ic_retry_small to Res.string.editor_action_retry)
        }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .fillMaxWidth()
            // It floats over the photo (UX-058): a tap on it must not reach the faces or the crop box under it.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .clip(shape)
            .background(SnackbarFill)
            .border(1.dp, IcecColors.Hairline, shape)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .heightIn(min = 48.dp)
            .padding(horizontal = 17.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Image(painterResource(Res.drawable.ic_error), null)
        BasicText(
            stringResource(message),
            Modifier.weight(1f).padding(vertical = 14.dp),
            style = TextStyle(Color.White, 14.sp, FontWeight.Medium, fontFamily = Pretendard(), lineHeight = 20.sp),
        )
        action?.let { (icon, label) ->
            Row(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(role = Role.Button, onClick = onAction)
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .padding(4.dp),
                Arrangement.spacedBy(4.dp),
                Alignment.CenterVertically,
            ) {
                Image(painterResource(icon), null, Modifier.size(12.dp))
                BasicText(
                    stringResource(label),
                    style = TextStyle(IcecColors.NeonLime, 13.sp, FontWeight.Bold, fontFamily = Pretendard(), lineHeight = 13.sp),
                )
            }
        }
    }
}

private val SnackbarFill = Color(0xFF1C1C1C)
private val CounterStyle = TextStyle(Color.White, 15.sp, FontWeight.SemiBold, letterSpacing = (-0.375).sp, lineHeight = 15.sp)
private val BarFill = Color(0xFF1E1E1E)
private val ViewportFill = Color(0xFF161616)
private val ItemFill = Color(0xFF1E1E1E)
private val GuideBlue = Color(0xCC3098FF)
private val SecondaryFill = Color(0xFF242424)
private val SecondaryStroke = Color(0xFF3A3A3A)

private val PreviewFaces = listOf(FaceBounds(0.1f, 0.2f, 0.3f, 0.4f), FaceBounds(0.5f, 0.3f, 0.7f, 0.5f))

@Preview
@Composable
private fun EditorSelectedPreview() {
    EditorContent(EditorState(faces = PreviewFaces, selected = setOf(1)), EditorActions())
}

@Preview
@Composable
private fun EditorNoSelectionPreview() {
    EditorContent(EditorState(faces = PreviewFaces), EditorActions())
}

@Preview
@Composable
private fun EditorExitDialogPreview() {
    EditorContent(EditorState(faces = PreviewFaces, exitDialog = true), EditorActions())
}

@Preview
@Composable
private fun EditorSavingPreview() {
    EditorContent(EditorState(faces = PreviewFaces, selected = setOf(0), saving = true), EditorActions())
}

@Preview
@Composable
private fun EditorSaveFailedPreview() {
    EditorContent(EditorState(faces = PreviewFaces, selected = setOf(0), saveError = SaveError.Failed), EditorActions())
}

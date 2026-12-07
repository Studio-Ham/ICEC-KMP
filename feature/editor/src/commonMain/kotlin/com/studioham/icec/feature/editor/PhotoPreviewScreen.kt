package com.studioham.icec.feature.editor

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studioham.icec.designsystem.EmptyMessage
import com.studioham.icec.designsystem.GlassAction
import com.studioham.icec.designsystem.GlassSurface
import com.studioham.icec.designsystem.IcecColors
import com.studioham.icec.designsystem.Pretendard
import com.studioham.icec.designsystem.TextAction
import com.studioham.icec.designsystem.hingeSplit
import com.studioham.icec.designsystem.isLiquidGlassAvailable
import com.studioham.icec.designsystem.resources.ic_photo_large
import com.studioham.icec.designsystem.resources.ic_retry
import com.studioham.icec.designsystem.separatingHinges
import com.studioham.icec.feature.editor.resources.Res
import com.studioham.icec.feature.editor.resources.editor_action_retry
import com.studioham.icec.feature.editor.resources.ic_mosaic
import com.studioham.icec.feature.editor.resources.ic_tool_edit
import com.studioham.icec.feature.editor.resources.ic_tool_mochi
import com.studioham.icec.feature.editor.resources.photo_edit_title
import com.studioham.icec.feature.editor.resources.photo_edit_tool_edit
import com.studioham.icec.feature.editor.resources.photo_edit_tool_mochi
import com.studioham.icec.feature.editor.resources.photo_edit_tool_mosaic
import com.studioham.icec.feature.editor.resources.photo_load_failed_body
import com.studioham.icec.feature.editor.resources.photo_load_failed_title
import com.studioham.icec.media.PhotoLibrary
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import com.studioham.icec.designsystem.resources.Res as DesignRes

/**
 * Wiki 기본 사진 편집: the chosen photo with the tool row. [onEdit] opens basic edit, [onMosaic] the existing face
 * analysis and [onMochi] the mochi deformation; all start from the original photo. Back returns to the Gallery's previous
 * position (D1).
 */
@Composable
fun PhotoPreviewScreen(
    photoId: String,
    library: PhotoLibrary,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onMosaic: () -> Unit,
    onMochi: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // UX-058: `다시 시도` reads the same photo again.
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember(photoId) { mutableStateOf(false) }
    val image by produceState<ImageBitmap?>(null, photoId, attempt) {
        value = null
        value = library.preview(photoId, PREVIEW_PX)
        failed = value == null
    }
    val retry: () -> Unit = {
        failed = false
        attempt++
    }
    PhotoPreviewContent(image, failed, retry, separatingHinges(), onBack, onEdit, onMosaic, onMochi, modifier)
}

/**
 * Figma Draft-2 `PhotoPreview` (727:719, 727:760): the photo with a [ToolRow] at the bottom (AC-19, build 10). A
 * separating hinge puts the photo before it and the row at the bottom of the pane after it; otherwise, wide windows
 * included, the row sits under the photo so the photo keeps the rest of the body.
 */
@Composable
internal fun PhotoPreviewContent(
    image: ImageBitmap?,
    failed: Boolean,
    onRetry: () -> Unit,
    hinges: List<Rect>,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onMosaic: () -> Unit,
    onMochi: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var area by remember { mutableStateOf(Rect.Zero) }
    // Above the branches: rotation, a window resize or a hinge keeps the row position (it is saveable).
    val row = rememberLazyListState()
    Column(modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing)) {
        BackTopBar(Res.string.photo_edit_title, onBack)
        Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { area = it.boundsInWindow() }) {
            val px = LocalDensity.current
            val split = hingeSplit(area, hinges, with(px) { MinHingePane.toPx() })
            when {
                split?.vertical == true -> {
                    Row {
                        PreviewPhoto(image, failed, onRetry, Modifier.width(with(px) { split.first.toDp() }).fillMaxHeight())
                        Spacer(Modifier.width(with(px) { split.gap.toDp() }))
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                            ToolRow(row, onEdit, onMosaic, onMochi)
                        }
                    }
                }

                split != null -> {
                    Column {
                        PreviewPhoto(image, failed, onRetry, Modifier.height(with(px) { split.first.toDp() }).fillMaxWidth())
                        Spacer(Modifier.height(with(px) { split.gap.toDp() }))
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                            ToolRow(row, onEdit, onMosaic, onMochi)
                        }
                    }
                }

                else -> {
                    Column {
                        PreviewPhoto(image, failed, onRetry, Modifier.weight(1f).fillMaxWidth())
                        ToolRow(row, onEdit, onMosaic, onMochi)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewPhoto(
    image: ImageBitmap?,
    failed: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.padding(16.dp), contentAlignment = Alignment.Center) {
        if (image == null) {
            if (failed) PhotoLoadFailed(onRetry)
            return@Box
        }
        val shape = RoundedCornerShape(12.dp)
        Image(
            image,
            null,
            Modifier.aspectRatio(image.width.toFloat() / image.height).clip(shape).border(1.dp, IcecColors.Hairline, shape),
        )
    }
}

/**
 * Figma 727:719 / 727:760: `편집`, `모자이크` and `모찌` in a [LazyRow], each a 104dp item with the same 64dp icon
 * circle above its name (user decision 2026-12-02). A window wide enough for all three centers them (31dp sides at
 * 390dp); a narrower one starts at the inset and scrolls, so at 320dp the third tool shows 64dp. A swipe only scrolls; a tap calls the tool's route event.
 */
@Composable
internal fun ToolRow(
    state: LazyListState,
    onEdit: () -> Unit,
    onMosaic: () -> Unit,
    onMochi: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tools =
        listOf(
            Triple(Res.drawable.ic_tool_edit, Res.string.photo_edit_tool_edit, onEdit),
            Triple(Res.drawable.ic_mosaic, Res.string.photo_edit_tool_mosaic, onMosaic),
            Triple(Res.drawable.ic_tool_mochi, Res.string.photo_edit_tool_mochi, onMochi),
        )
    // The body is already inside the safe area. Android's edge back gesture takes swipes from the screen side, so the
    // tools rest out of its zone too (at least 16dp), like the crop corners of basic edit.
    val inset =
        WindowInsets.systemGestures
            .exclude(WindowInsets.safeDrawing)
            .only(WindowInsetsSides.Horizontal)
            .union(WindowInsets(left = 16.dp, right = 16.dp))
            .asPaddingValues()
    val direction = LocalLayoutDirection.current
    LazyRow(
        modifier.fillMaxWidth(),
        state,
        contentPadding =
            PaddingValues(
                start = inset.calculateStartPadding(direction),
                end = inset.calculateEndPadding(direction),
                top = ToolRowTop,
                bottom = ToolRowBottom,
            ),
        horizontalArrangement = Arrangement.spacedBy(ToolGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Top,
    ) {
        items(tools) { (icon, label, onClick) -> ToolItem(icon, label, onClick) }
    }
}

/**
 * One tool button: the 24dp white icon in a 64dp circle (fill #2C2C2C, 1.2dp line #737373, like the old palette), 8dp,
 * then its 14sp name; 104 x 100dp with 4dp above and below (Figma 727:775), taller when large fonts wrap.
 */
@Composable
private fun ToolItem(
    icon: DrawableResource,
    label: StringResource,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .width(ToolWidth)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = ToolItemVertical),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // iOS 26+ (Figma 854:1315): the circle is native glass that taps like the item; the name below stays Compose.
        GlassSurface(listOf(GlassAction(null, onClick = onClick)), Modifier.size(ToolCircle)) {
            Box(
                Modifier
                    .size(ToolCircle)
                    .then(
                        if (isLiquidGlassAvailable) {
                            Modifier
                        } else {
                            Modifier.clip(CircleShape).background(ToolCircleFill).border(1.2.dp, ToolCircleStroke, CircleShape)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Image(painterResource(icon), null, Modifier.size(24.dp), colorFilter = ColorFilter.tint(Color.White))
            }
        }
        BasicText(
            stringResource(label),
            Modifier.padding(top = 8.dp),
            style = TextStyle(Color.White, 14.sp, FontWeight.Medium, fontFamily = Pretendard(), textAlign = TextAlign.Center),
        )
    }
}

private const val PREVIEW_PX = 2048
internal const val TOOL_COUNT = 3
internal val ToolWidth = 104.dp
internal val ToolGap = 8.dp
internal val ToolCircle = 64.dp

/** Figma 727:734: the 124dp bar is 8dp, the 100dp item (4dp, circle, 8dp, 20dp label, 4dp) and 16dp. */
internal val ToolRowTop = 8.dp
internal val ToolRowBottom = 16.dp
internal val ToolItemVertical = 4.dp
private val ToolCircleFill = Color(0xFF2C2C2C)
private val ToolCircleStroke = Color(0xFF737373)

/** The narrowest hinge pane; a pane under the 360dp the three tools and their sides need scrolls the row. */
private val MinHingePane = 253.dp

@Preview
@Composable
private fun PhotoPreviewPreview() {
    PhotoPreviewContent(null, false, {}, emptyList(), {}, {}, {}, {})
}

/** The 320dp window: the third tool shows 64dp and the row scrolls. */
@Preview(widthDp = 320)
@Composable
private fun ToolRowPreview() {
    ToolRow(rememberLazyListState(), {}, {}, {})
}

/** UX-058 (Figma 897:2852, 897:4443): the gallery's load failure message where the photo would be. */
@Composable
internal fun PhotoLoadFailed(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // A short photo area or a large font scrolls the message, so `다시 시도` stays reachable.
    EmptyMessage(
        DesignRes.drawable.ic_photo_large,
        stringResource(Res.string.photo_load_failed_title),
        stringResource(Res.string.photo_load_failed_body),
        modifier.verticalScroll(rememberScrollState()),
    ) {
        TextAction(DesignRes.drawable.ic_retry, stringResource(Res.string.editor_action_retry), onClick = onRetry)
    }
}

@Preview
@Composable
private fun PhotoLoadFailedPreview() {
    PhotoPreviewContent(null, true, {}, emptyList(), {}, {}, {}, {})
}

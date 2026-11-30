package com.studioham.icec.feature.editor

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studioham.icec.designsystem.IcecColors
import com.studioham.icec.designsystem.Pretendard
import com.studioham.icec.designsystem.hingeSplit
import com.studioham.icec.designsystem.isSideBySide
import com.studioham.icec.designsystem.separatingHinges
import com.studioham.icec.feature.editor.resources.Res
import com.studioham.icec.feature.editor.resources.ic_mosaic
import com.studioham.icec.feature.editor.resources.ic_tool_edit
import com.studioham.icec.feature.editor.resources.ic_tool_mochi
import com.studioham.icec.feature.editor.resources.palette_background
import com.studioham.icec.feature.editor.resources.photo_edit_title
import com.studioham.icec.feature.editor.resources.photo_edit_tool_edit
import com.studioham.icec.feature.editor.resources.photo_edit_tool_mochi
import com.studioham.icec.feature.editor.resources.photo_edit_tool_mosaic
import com.studioham.icec.media.PhotoLibrary
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * Wiki 기본 사진 편집: the chosen photo with the tool palette. [onEdit] opens basic edit, [onMosaic] the existing face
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
    val image by produceState<ImageBitmap?>(null, photoId) { value = library.preview(photoId, PREVIEW_PX) }
    PhotoPreviewContent(image, separatingHinges(), onBack, onEdit, onMosaic, onMochi, modifier)
}

/**
 * Figma `[탐색] 사진 미리보기와 도구 팔레트` (623:87). A separating hinge puts the photo and the palette on its two sides;
 * otherwise wide windows put the palette beside the photo and narrow ones below it (Wiki 적응형 배치).
 */
@Composable
internal fun PhotoPreviewContent(
    image: ImageBitmap?,
    hinges: List<Rect>,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onMosaic: () -> Unit,
    onMochi: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val beside = isSideBySide()
    var area by remember { mutableStateOf(Rect.Zero) }
    Column(modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing)) {
        BackTopBar(Res.string.photo_edit_title, onBack)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { area = it.boundsInWindow() }) {
            val px = LocalDensity.current
            val width = maxWidth
            val split = hingeSplit(area, hinges, with(px) { MinHingePane.toPx() })
            // A short window (under about 330dp) keeps 40% for the photo; the palette then falls back to its three buttons.
            val paletteHeight = (maxHeight * 0.45f).coerceIn(PaletteMinHeight, PaletteMaxHeight).coerceAtMost(maxHeight * 0.6f)
            when {
                split?.vertical == true -> {
                    Row {
                        PreviewPhoto(image, Modifier.width(with(px) { split.first.toDp() }).fillMaxHeight())
                        Spacer(Modifier.width(with(px) { split.gap.toDp() }))
                        ToolPalette(onEdit, onMosaic, onMochi, Modifier.weight(1f).fillMaxHeight())
                    }
                }

                split != null -> {
                    Column {
                        PreviewPhoto(image, Modifier.height(with(px) { split.first.toDp() }).fillMaxWidth())
                        Spacer(Modifier.height(with(px) { split.gap.toDp() }))
                        ToolPalette(onEdit, onMosaic, onMochi, Modifier.weight(1f).fillMaxWidth())
                    }
                }

                // A narrow split window under 480dp tall stays one column (Wiki: 좁은 분할 창은 아래).
                beside -> {
                    Row {
                        PreviewPhoto(image, Modifier.weight(1f).fillMaxHeight())
                        // Like basic edit: at most half the width, so a window near 580dp keeps room for the photo.
                        ToolPalette(onEdit, onMosaic, onMochi, Modifier.width(minOf(PaletteColumn, width / 2)).fillMaxHeight())
                    }
                }

                else -> {
                    Column {
                        PreviewPhoto(image, Modifier.weight(1f).fillMaxWidth())
                        ToolPalette(
                            onEdit,
                            onMosaic,
                            onMochi,
                            Modifier.fillMaxWidth().height(paletteHeight),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewPhoto(
    image: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    Box(modifier.padding(16.dp), contentAlignment = Alignment.Center) {
        if (image == null) return@Box
        val shape = RoundedCornerShape(12.dp)
        Image(
            image,
            null,
            Modifier.aspectRatio(image.width.toFloat() / image.height).clip(shape).border(1.dp, IcecColors.Hairline, shape),
        )
    }
}

/**
 * The 3-slot palette vector (Figma 648:436) with separate round buttons over its slots (anchors 652:385). It scales as one
 * piece, so a hinge never passes between the palette and its buttons; scale 0.75 or more keeps every button at least 48dp
 * and 25dp x scale apart. Below that the buttons stand alone: in a row from [MinHingePane] wide, else in a column.
 */
@Composable
internal fun ToolPalette(
    onEdit: () -> Unit,
    onMosaic: () -> Unit,
    onMochi: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tools =
        listOf(
            PaletteTool(Res.drawable.ic_tool_edit, Res.string.photo_edit_tool_edit, DpOffset(28.dp, 61.dp), onEdit),
            PaletteTool(Res.drawable.ic_mosaic, Res.string.photo_edit_tool_mosaic, DpOffset(137.dp, 60.dp), onMosaic),
            PaletteTool(Res.drawable.ic_tool_mochi, Res.string.photo_edit_tool_mochi, DpOffset(246.dp, 61.dp), onMochi),
        )
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val fit = minOf((maxWidth - 32.dp) / PaletteWidth, (maxHeight - 32.dp) / PaletteHeight)
        when {
            fit >= MIN_SCALE -> {
                val s = fit.coerceAtMost(1.25f)
                Box(Modifier.requiredSize(PaletteWidth * s, PaletteHeight * s)) {
                    Image(painterResource(Res.drawable.palette_background), null, Modifier.fillMaxSize())
                    tools.forEach { ToolButton(it, s, Modifier.offset(it.anchor.x * s, it.anchor.y * s)) }
                }
            }

            // Too small for the palette with 48dp buttons (a short or narrow window): the buttons alone, scrolling with large fonts.
            maxWidth >= MinHingePane -> {
                Row(
                    Modifier.padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    tools.forEach { ToolButton(it, MIN_SCALE) }
                }
            }

            else -> {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    tools.forEach { ToolButton(it, MIN_SCALE) }
                }
            }
        }
    }
}

/** A palette tool; [anchor] is its button's offset on the unscaled palette. */
private class PaletteTool(
    val icon: DrawableResource,
    val label: StringResource,
    val anchor: DpOffset,
    val onClick: () -> Unit,
)

/** Figma 623:103 / 623:109: a 64dp circle and its name, scaled with the palette. Both are one named button. */
@Composable
private fun ToolButton(
    tool: PaletteTool,
    s: Float,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.requiredWidth(84.dp * s).clip(RoundedCornerShape(12.dp * s)).clickable(role = Role.Button, onClick = tool.onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .requiredSize(64.dp * s)
                .clip(CircleShape)
                .background(ButtonFill)
                .border((1.2f * s).dp, ButtonStroke, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(tool.icon), null, Modifier.size(24.dp * s))
        }
        BasicText(
            stringResource(tool.label),
            Modifier.padding(top = 9.dp * s),
            style = TextStyle(Color.White, (16 * s).sp, FontWeight.SemiBold, fontFamily = Pretendard(), textAlign = TextAlign.Center),
        )
    }
}

private const val PREVIEW_PX = 2048
private val PaletteWidth = 358.dp
private val PaletteHeight = 222.dp
private val PaletteColumn = 390.dp

/** The three buttons in a row at scale 0.75 (3 x 63dp + 2 x 16dp gaps + 2 x 16dp sides): the narrowest row fallback and hinge pane. */
private val MinHingePane = 253.dp

/** At this scale the buttons are 48dp and still apart. */
private const val MIN_SCALE = 0.75f
private val PaletteMinHeight: Dp = PaletteHeight * 0.75f + 32.dp
private val PaletteMaxHeight: Dp = PaletteHeight + 32.dp
private val ButtonFill = Color(0xFF2C2C2C)
private val ButtonStroke = Color(0xFF737373)

@Preview
@Composable
private fun PhotoPreviewPreview() {
    PhotoPreviewContent(null, emptyList(), {}, {}, {}, {})
}

@Preview
@Composable
private fun ToolPalettePreview() {
    ToolPalette({}, {}, {}, Modifier.size(390.dp, 254.dp))
}

/** The row fallback of a short window and the column fallback of a window under 253dp wide. */
@Preview
@Composable
private fun ToolPaletteFallbackPreview() {
    Column {
        ToolPalette({}, {}, {}, Modifier.size(300.dp, 160.dp))
        ToolPalette({}, {}, {}, Modifier.size(220.dp, 420.dp))
    }
}

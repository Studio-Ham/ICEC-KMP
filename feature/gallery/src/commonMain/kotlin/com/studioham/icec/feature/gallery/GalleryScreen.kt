package com.studioham.icec.feature.gallery

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studioham.icec.designsystem.ContentMaxWidth
import com.studioham.icec.designsystem.IcecColors
import com.studioham.icec.designsystem.NavigationButton
import com.studioham.icec.designsystem.NavigationIcon
import com.studioham.icec.designsystem.Pretendard
import com.studioham.icec.designsystem.isLiquidGlassAvailable
import com.studioham.icec.designsystem.resources.ic_retry
import com.studioham.icec.feature.gallery.resources.Res
import com.studioham.icec.feature.gallery.resources.gallery_back
import com.studioham.icec.feature.gallery.resources.gallery_count
import com.studioham.icec.feature.gallery.resources.gallery_date_other_year
import com.studioham.icec.feature.gallery.resources.gallery_date_this_year
import com.studioham.icec.feature.gallery.resources.gallery_date_today
import com.studioham.icec.feature.gallery.resources.gallery_date_yesterday
import com.studioham.icec.feature.gallery.resources.gallery_empty_body
import com.studioham.icec.feature.gallery.resources.gallery_empty_title
import com.studioham.icec.feature.gallery.resources.gallery_limited_allow_all
import com.studioham.icec.feature.gallery.resources.gallery_limited_allow_all_description
import com.studioham.icec.feature.gallery.resources.gallery_limited_banner
import com.studioham.icec.feature.gallery.resources.gallery_load_failed_body
import com.studioham.icec.feature.gallery.resources.gallery_load_failed_title
import com.studioham.icec.feature.gallery.resources.gallery_months
import com.studioham.icec.feature.gallery.resources.gallery_permission_allow
import com.studioham.icec.feature.gallery.resources.gallery_permission_body
import com.studioham.icec.feature.gallery.resources.gallery_permission_title
import com.studioham.icec.feature.gallery.resources.gallery_photo_description
import com.studioham.icec.feature.gallery.resources.gallery_photo_unavailable
import com.studioham.icec.feature.gallery.resources.gallery_retry
import com.studioham.icec.feature.gallery.resources.gallery_scroll_top
import com.studioham.icec.feature.gallery.resources.gallery_title
import com.studioham.icec.feature.gallery.resources.ic_alert
import com.studioham.icec.feature.gallery.resources.ic_arrow_up
import com.studioham.icec.feature.gallery.resources.ic_back
import com.studioham.icec.feature.gallery.resources.ic_chevron
import com.studioham.icec.feature.gallery.resources.ic_gear
import com.studioham.icec.feature.gallery.resources.ic_photo_large
import com.studioham.icec.media.Photo
import com.studioham.icec.media.PhotoAccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import com.studioham.icec.designsystem.resources.Res as DesignRes

private val TileBackground = Color(0xFF121212)
private val SnackbarBackground = Color(0xFF1C1C1C)

@Composable
fun GalleryScreen(
    viewModel: GalleryViewModel,
    onBack: () -> Unit,
    onPhotoSelected: (Photo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val access by viewModel.access.collectAsStateWithLifecycle()
    val photos by viewModel.photos.collectAsStateWithLifecycle()
    var unavailable by remember { mutableStateOf(false) }
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect {
            when (it) {
                is GalleryEffect.OpenPhoto -> onPhotoSelected(it.photo)
                GalleryEffect.PhotoUnavailable -> unavailable = true
            }
        }
    }
    if (unavailable) {
        LaunchedEffect(Unit) {
            delay(3.seconds)
            unavailable = false
        }
    }
    Box(modifier) {
        GalleryContent(
            access,
            photos,
            onBack,
            viewModel::onAllowClick,
            viewModel::onRetryClick,
            viewModel::onPhotoClick,
            viewModel::onLoadMore,
            viewModel::thumbnail,
        )
        if (unavailable) UnavailableSnackbar(Modifier.align(Alignment.BottomStart))
    }
}

/** Figma `[승인] 화면 2-Snackbar: 사진 로드 실패` (340:326), UX-030. */
@Composable
private fun UnavailableSnackbar(modifier: Modifier = Modifier) {
    Row(
        modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(start = 16.dp, end = 80.dp, bottom = 24.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SnackbarBackground)
            .border(1.dp, IcecColors.AlertRed.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Image(painterResource(Res.drawable.ic_alert), null)
        BasicText(
            stringResource(Res.string.gallery_photo_unavailable),
            style = TextStyle(Color.White, 14.sp, FontWeight.Medium, fontFamily = Pretendard()),
        )
    }
}

@Composable
private fun GalleryContent(
    access: PhotoAccess,
    photos: PhotosState,
    onBack: () -> Unit,
    onAllowClick: () -> Unit,
    onRetryClick: () -> Unit,
    onPhotoClick: (Photo) -> Unit,
    onLoadMore: () -> Unit,
    thumbnail: suspend (Photo, Int) -> ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    val allowed = access == PhotoAccess.Granted || access == PhotoAccess.Limited
    val count =
        (photos as? PhotosState.Loaded)
            ?.takeIf { allowed && it.sections.isNotEmpty() }
            ?.total
            ?.takeIf { it > 0 }
    val loaded = photos as? PhotosState.Loaded
    val showsGrid = loaded != null && (loaded.sections.isNotEmpty() || (!loaded.appendFailed && loaded.next != null))
    val limited = access == PhotoAccess.Limited
    // iOS 26+ (Figma 854:514): the bar has no fill and floats over the grid, which scrolls under a dark fade.
    val glass = isLiquidGlassAvailable
    val density = LocalDensity.current
    var barHeight by remember { mutableStateOf(56.dp) }
    Box(modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize()) {
            if (!glass) {
                TopBar(count, onBack, glass = false)
            } else if (!showsGrid) {
                Spacer(Modifier.height(barHeight))
            }
            // UX-049, Figma 702:587: in Limited the banner sits above the Empty and LoadFailed messages.
            if (limited && photos != PhotosState.Loading && !showsGrid) {
                LimitedAccessBanner(onAllowClick, Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp))
            }
            Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) {
                when {
                    !allowed -> {
                        Message(Res.drawable.ic_photo_large, Res.string.gallery_permission_title, Res.string.gallery_permission_body) {
                            TextAction(Res.drawable.ic_gear, Res.string.gallery_permission_allow, chevron = true, onClick = onAllowClick)
                        }
                    }

                    photos is PhotosState.LoadFailed -> {
                        Message(Res.drawable.ic_photo_large, Res.string.gallery_load_failed_title, Res.string.gallery_load_failed_body) {
                            TextAction(DesignRes.drawable.ic_retry, Res.string.gallery_retry, chevron = false, onClick = onRetryClick)
                        }
                    }

                    photos is PhotosState.Loaded && photos.sections.isEmpty() && photos.appendFailed -> {
                        Message(Res.drawable.ic_photo_large, Res.string.gallery_load_failed_title, Res.string.gallery_load_failed_body) {
                            TextAction(DesignRes.drawable.ic_retry, Res.string.gallery_retry, chevron = false, onClick = onLoadMore)
                        }
                    }

                    photos is PhotosState.Loaded && photos.sections.isEmpty() && photos.next == null -> {
                        Message(Res.drawable.ic_photo_large, Res.string.gallery_empty_title, Res.string.gallery_empty_body)
                    }

                    photos is PhotosState.Loaded && showsGrid -> {
                        PhotoGrid(
                            photos.sections,
                            photos.next,
                            onPhotoClick,
                            onLoadMore,
                            thumbnail,
                            onAllowClick.takeIf { limited },
                            topInset = if (glass) barHeight else 0.dp,
                        )
                    }

                    else -> {
                        Unit
                    }
                }
            }
        }
        if (glass) {
            TopBar(
                count,
                onBack,
                glass = true,
                Modifier
                    .onSizeChanged { barHeight = with(density) { it.height.toDp() } }
                    // The bar floats over the grid: it takes the taps on it, and VoiceOver reads it first.
                    .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                    .semantics {
                        isTraversalGroup = true
                        traversalIndex = -1f
                    },
            )
        }
    }
}

/** Figma 702:418, UX-049: limited access banner; no close button in the MVP. */
@Composable
private fun LimitedAccessBanner(
    onAllowClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(Res.string.gallery_limited_allow_all_description)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(IcecColors.StudioSlate)
            .border(1.dp, IcecColors.Hairline, RoundedCornerShape(12.dp))
            .padding(start = 16.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        BasicText(
            stringResource(Res.string.gallery_limited_banner),
            Modifier.weight(1f).padding(vertical = 8.dp),
            TextStyle(IcecColors.MutedSlate, 14.sp, fontFamily = Pretendard(), lineHeight = 22.75.sp),
        )
        TextAction(
            null,
            Res.string.gallery_limited_allow_all,
            chevron = false,
            Modifier.semantics { contentDescription = description },
            onAllowClick,
        )
    }
}

/** Figma 506:369 (`TopAppBar / Gallery` in 316:2412) */
@Composable
private fun TopBar(
    count: Int?,
    onBack: () -> Unit,
    glass: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .drawBehind {
                if (glass) {
                    // Figma 854:579: black 92% at the top to clear, 48dp past the bar, over the scrolling photos.
                    val height = size.height + GlassFade.toPx()
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.92f),
                            0.55f to Color.Black.copy(alpha = 0.55f),
                            1f to Color.Transparent,
                            endY = height,
                        ),
                        size = Size(size.width, height),
                    )
                } else {
                    drawRect(IcecColors.StudioSlate)
                    drawLine(IcecColors.Hairline, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                }
            },
    ) {
        NavigationButton(
            onBack,
            stringResource(Res.string.gallery_back),
            NavigationIcon.Back,
            Modifier.padding(start = 12.dp).align(Alignment.CenterStart),
        ) { buttonModifier ->
            Box(buttonModifier.size(48.dp).clickable(role = Role.Button, onClick = onBack), Alignment.Center) {
                Image(painterResource(Res.drawable.ic_back), stringResource(Res.string.gallery_back))
            }
        }
        BasicText(
            stringResource(Res.string.gallery_title),
            Modifier.align(Alignment.Center).semantics { heading() },
            TextStyle(
                Color.White,
                15.sp,
                FontWeight.SemiBold,
                fontFamily = Pretendard(),
                letterSpacing = (-0.375).sp,
                lineHeight = 22.5.sp,
            ),
        )
        if (count != null) {
            BasicText(
                countText(count),
                Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
                TextStyle(IcecColors.MutedSlate, 14.sp, fontFamily = Pretendard(), letterSpacing = (-0.35).sp, lineHeight = 21.sp),
            )
        }
    }
}

/** Figma 316:2412: date sections, adaptive columns (3 on a phone), 2dp gaps, scroll-to-top button. */
@Composable
private fun PhotoGrid(
    sections: List<PhotoSection>,
    next: Int?,
    onPhotoClick: (Photo) -> Unit,
    onLoadMore: () -> Unit,
    thumbnail: suspend (Photo, Int) -> ImageBitmap?,
    onAllowClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
) {
    val gridState = rememberLazyGridState()
    val loadMore by rememberUpdatedState(onLoadMore)
    // The banner is one more grid item; without it totalItemsCount never matches and paging stops.
    val itemCount = sections.sumOf { it.photos.size + 1 } + if (onAllowClick != null) 1 else 0
    LaunchedEffect(next, itemCount) {
        if (next == null) return@LaunchedEffect
        snapshotFlow {
            val layout = gridState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            if (layout.totalItemsCount == itemCount && itemCount - lastVisible - 1 <= 30) {
                gridState.isScrollInProgress
            } else {
                null
            }
        }.filterNotNull().collect { loadMore() }
    }
    val scope = rememberCoroutineScope()
    val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
    Box(modifier.fillMaxSize()) {
        // #34: at least 120dp per tile; a portrait phone (about 390dp) still gets 3 columns.
        LazyVerticalGrid(
            GridCells.Adaptive(120.dp),
            Modifier.fillMaxSize(),
            gridState,
            PaddingValues(top = 12.dp + topInset, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // Figma 702:519: the banner scrolls with the grid.
            if (onAllowClick != null) {
                item(key = "limited-banner", span = { GridItemSpan(maxLineSpan) }) {
                    LimitedAccessBanner(onAllowClick, Modifier.padding(horizontal = 16.dp))
                }
            }
            sections.forEachIndexed { index, section ->
                item(key = section.date.toString(), span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(section.date, today, Modifier.padding(top = if (index == 0 && onAllowClick == null) 0.dp else 22.dp))
                }
                items(section.photos, key = { it.id }) { PhotoTile(it, section.date, today, onPhotoClick, thumbnail) }
            }
        }
        if (sections.isEmpty()) return@Box
        NavigationButton(
            { scope.launch { gridState.animateScrollToItem(0) } },
            stringResource(Res.string.gallery_scroll_top),
            NavigationIcon.ScrollTop,
            Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 24.dp),
        ) { buttonModifier ->
            Box(
                buttonModifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(IcecColors.StudioSlate)
                    .border(BorderStroke(1.dp, IcecColors.NeonLime), CircleShape)
                    .clickable(role = Role.Button) { scope.launch { gridState.animateScrollToItem(0) } },
                Alignment.Center,
            ) { Image(painterResource(Res.drawable.ic_arrow_up), stringResource(Res.string.gallery_scroll_top)) }
        }
    }
}

@Composable
private fun SectionHeader(
    date: LocalDate,
    today: LocalDate,
    modifier: Modifier = Modifier,
) {
    BasicText(
        dateLabel(date, today),
        modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        style =
            TextStyle(
                Color.White,
                14.sp,
                FontWeight.Medium,
                fontFamily = Pretendard(),
                letterSpacing = (-0.35).sp,
                lineHeight = 21.sp,
            ),
    )
}

@Composable
private fun PhotoTile(
    photo: Photo,
    date: LocalDate,
    today: LocalDate,
    onPhotoClick: (Photo) -> Unit,
    thumbnail: suspend (Photo, Int) -> ImageBitmap?,
) {
    val description = stringResource(Res.string.gallery_photo_description, dateLabel(date, today))
    Box(
        Modifier
            .aspectRatio(1f)
            .background(TileBackground)
            .clickable(role = Role.Button) { onPhotoClick(photo) }
            .semantics { contentDescription = description },
    ) {
        // ponytail: one request per visible tile, no cache; add an LRU cache if scrolling back reloads visibly.
        val sizePx = with(LocalDensity.current) { 130.dp.toPx().roundToInt() }
        val image by produceState<ImageBitmap?>(null, photo.id) { value = thumbnail(photo, sizePx) }
        image?.let { Image(BitmapPainter(it), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** PermissionRequired (316:2477), Empty (316:2506), LoadFailed (340:294). */
@Composable
private fun Message(
    icon: DrawableResource,
    title: StringResource,
    body: StringResource,
    action: @Composable () -> Unit = {},
) {
    Column(Modifier.widthIn(max = ContentMaxWidth), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(icon), null)
        Spacer(Modifier.height(16.dp))
        BasicText(
            stringResource(title),
            Modifier.semantics { heading() },
            style =
                TextStyle(
                    Color.White,
                    18.sp,
                    FontWeight.Bold,
                    fontFamily = Pretendard(),
                    letterSpacing = (-0.45).sp,
                    lineHeight = 27.sp,
                ),
        )
        BasicText(
            stringResource(body),
            style = TextStyle(IcecColors.MutedSlate, 14.sp, fontFamily = Pretendard(), lineHeight = 22.75.sp, textAlign = TextAlign.Center),
        )
        Spacer(Modifier.height(12.dp))
        action()
    }
}

@Composable
private fun TextAction(
    icon: DrawableResource?,
    label: StringResource,
    chevron: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        if (icon != null) Image(painterResource(icon), null, Modifier.size(16.dp), colorFilter = ColorFilter.tint(IcecColors.NeonLime))
        BasicText(
            stringResource(label),
            style = TextStyle(IcecColors.NeonLime, 14.sp, FontWeight.Medium, fontFamily = Pretendard(), lineHeight = 21.sp),
        )
        if (chevron) Image(painterResource(Res.drawable.ic_chevron), null, Modifier.size(16.dp))
    }
}

@Composable
private fun countText(count: Int): String = pluralStringResource(Res.plurals.gallery_count, count, count.withThousands())

@Composable
private fun dateLabel(
    date: LocalDate,
    today: LocalDate,
): String {
    val month = stringArrayResource(Res.array.gallery_months)[date.month.ordinal]
    val day = date.day.toString()
    return when {
        date == today -> stringResource(Res.string.gallery_date_today, month, day)
        date == today.minus(1, DateTimeUnit.DAY) -> stringResource(Res.string.gallery_date_yesterday, month, day)
        date.year == today.year -> stringResource(Res.string.gallery_date_this_year, month, day)
        else -> stringResource(Res.string.gallery_date_other_year, month, day, date.year.toString())
    }
}

internal fun Int.withThousands(): String =
    toString()
        .reversed()
        .chunked(3)
        .joinToString(",")
        .reversed()

@Preview
@Composable
private fun PermissionRequiredPreview() {
    GalleryContent(PhotoAccess.NotDetermined, PhotosState.Loading, {}, {}, {}, {}, {}, { _, _ -> null })
}

@Preview
@Composable
private fun EmptyPreview() {
    GalleryContent(PhotoAccess.Granted, PhotosState.Loaded(emptyList(), total = 0), {}, {}, {}, {}, {}, { _, _ -> null })
}

@Preview
@Composable
private fun LoadFailedPreview() {
    GalleryContent(PhotoAccess.Granted, PhotosState.LoadFailed, {}, {}, {}, {}, {}, { _, _ -> null })
}

@Preview
@Composable
private fun LimitedAccessBannerPreview() {
    LimitedAccessBanner({})
}

@Preview
@Composable
private fun LimitedEmptyPreview() {
    GalleryContent(PhotoAccess.Limited, PhotosState.Loaded(emptyList(), total = 0), {}, {}, {}, {}, {}, { _, _ -> null })
}

/** How far the iOS 26 glass bar fade reaches below the bar (Figma 854:579 is 104dp tall). */
private val GlassFade = 48.dp

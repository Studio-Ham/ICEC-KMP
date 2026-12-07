package com.studioham.icec.feature.editor.mochi.recording

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studioham.icec.designsystem.GlassAction
import com.studioham.icec.designsystem.GlassSurface
import com.studioham.icec.designsystem.IcecColors
import com.studioham.icec.designsystem.Pretendard
import com.studioham.icec.designsystem.isTwoPane
import com.studioham.icec.feature.editor.mochi.NoticeSnackbar
import com.studioham.icec.feature.editor.resources.Res
import com.studioham.icec.feature.editor.resources.editor_error_no_space
import com.studioham.icec.feature.editor.resources.editor_error_permission
import com.studioham.icec.feature.editor.resources.ic_check
import com.studioham.icec.feature.editor.resources.mochi_recording_active_label
import com.studioham.icec.feature.editor.resources.mochi_recording_close
import com.studioham.icec.feature.editor.resources.mochi_recording_elapsed
import com.studioham.icec.feature.editor.resources.mochi_recording_failed
import com.studioham.icec.feature.editor.resources.mochi_recording_interrupted
import com.studioham.icec.feature.editor.resources.mochi_recording_low_space
import com.studioham.icec.feature.editor.resources.mochi_recording_pause
import com.studioham.icec.feature.editor.resources.mochi_recording_play
import com.studioham.icec.feature.editor.resources.mochi_recording_playback_failed
import com.studioham.icec.feature.editor.resources.mochi_recording_playback_time
import com.studioham.icec.feature.editor.resources.mochi_recording_replay
import com.studioham.icec.feature.editor.resources.mochi_recording_result_title
import com.studioham.icec.feature.editor.resources.mochi_recording_save
import com.studioham.icec.feature.editor.resources.mochi_recording_save_failed
import com.studioham.icec.feature.editor.resources.mochi_recording_saved
import com.studioham.icec.feature.editor.resources.mochi_recording_share
import com.studioham.icec.feature.editor.resources.mochi_recording_share_failed
import com.studioham.icec.feature.editor.resources.mochi_recording_start
import com.studioham.icec.feature.editor.resources.mochi_recording_stop_action
import com.studioham.icec.media.MochiClipPlayer
import com.studioham.icec.media.MochiPlaybackState
import com.studioham.icec.media.MochiPlaybackStatus
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.seconds

internal val MochiRecordingIssue.message: StringResource
    get() =
        when (this) {
            MochiRecordingIssue.StartFailed -> Res.string.mochi_recording_failed
            MochiRecordingIssue.Interrupted -> Res.string.mochi_recording_interrupted
            MochiRecordingIssue.InsufficientStorage -> Res.string.mochi_recording_low_space
        }

internal val MochiClipIssue.message: StringResource
    get() =
        when (this) {
            MochiClipIssue.NoSpace -> Res.string.editor_error_no_space
            MochiClipIssue.NoPermission -> Res.string.editor_error_permission
            MochiClipIssue.SaveFailed -> Res.string.mochi_recording_save_failed
            MochiClipIssue.ShareFailed -> Res.string.mochi_recording_share_failed
        }

/**
 * Figma 727:801 / 727:874: one flat top bar control, a 20dp mark slot over a small label. Idle shows a red dot and
 * `녹화`; recording shows a red stop square and `녹화 중`, read as `녹화 종료`, and a tap stops at once with no
 * confirmation and opens the result. Nothing shows while the result covers the editor.
 */
@Composable
internal fun MochiRecordingTopBarAction(
    controller: MochiRecordingController,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    useNativeGlass: Boolean = true,
) {
    RecordingAction(controller.phase, enabled && controller.canStart, controller::start, controller::stop, useNativeGlass, modifier)
}

@Composable
private fun RecordingAction(
    phase: MochiRecordingPhase,
    canStart: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    useNativeGlass: Boolean,
    modifier: Modifier = Modifier,
) {
    when (phase) {
        MochiRecordingPhase.Idle -> {
            RecordingControl(
                false,
                Res.string.mochi_recording_start,
                Res.string.mochi_recording_start,
                canStart,
                onStart,
                useNativeGlass,
                modifier,
            )
        }

        MochiRecordingPhase.Recording -> {
            RecordingControl(
                true,
                Res.string.mochi_recording_active_label,
                Res.string.mochi_recording_stop_action,
                true,
                onStop,
                useNativeGlass,
                modifier,
            )
        }

        // The same place and size while the recorder starts or finishes the file; a tap does nothing.
        MochiRecordingPhase.Preparing, MochiRecordingPhase.Finalizing -> {
            RecordingControl(
                true,
                Res.string.mochi_recording_active_label,
                Res.string.mochi_recording_stop_action,
                false,
                {},
                useNativeGlass,
                modifier,
            )
        }

        MochiRecordingPhase.Preview -> {}
    }
}

/**
 * At least 52 x 48dp; a large font makes it taller, never wider than its label. The screen reader hears [action].
 * On iOS 26+ it sits in a glass capsule (Figma 854:4243).
 */
@Composable
private fun RecordingControl(
    recording: Boolean,
    label: StringResource,
    action: StringResource,
    enabled: Boolean,
    onClick: () -> Unit,
    useNativeGlass: Boolean,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(action)
    // The mark stays red even while recording cannot start yet (2026-12-05 TestFlight review); the label greys out.
    val red = RecordRed
    GlassSurface(listOf(GlassAction(description, enabled, onClick)), modifier, useNativeGlass) {
        Column(
            Modifier
                .widthIn(min = 52.dp)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .semantics(mergeDescendants = true) { contentDescription = description }
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                if (recording) {
                    Box(Modifier.size(18.dp).border(1.5.dp, red, CircleShape))
                    Box(Modifier.size(8.dp).background(red, RoundedCornerShape(2.dp)))
                } else {
                    Box(Modifier.size(15.dp).background(if (enabled) Color.White else Color.Gray, CircleShape))
                    Box(Modifier.size(12.dp).background(red, CircleShape))
                }
            }
            BasicText(
                stringResource(label),
                Modifier.padding(top = 2.dp).clearAndSetSemantics {},
                style =
                    recordingText(
                        12,
                        if (!enabled) {
                            Color.Gray
                        } else if (recording) {
                            RecordLabelRed
                        } else {
                            Color.White
                        },
                        if (recording) FontWeight.SemiBold else FontWeight.Medium,
                        TextAlign.Center,
                    ),
            )
        }
    }
}

/**
 * Figma 727:874: the inline `● 00:12` at the end of the status row, from Preparing to Finalizing, so idle keeps no
 * room for it. It shows before capture starts and stays until capture ends, and its width is reserved for the widest
 * time, so the row never changes while frames are captured.
 */
@Composable
internal fun MochiRecordingElapsed(
    controller: MochiRecordingController,
    modifier: Modifier = Modifier,
) {
    if (controller.phase == MochiRecordingPhase.Idle || controller.phase == MochiRecordingPhase.Preview) return
    val style = recordingText(13)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(RecordRed, CircleShape))
        Box {
            BasicText(
                stringResource(Res.string.mochi_recording_elapsed, "88:88"),
                Modifier.alpha(0f).clearAndSetSemantics {},
                style = style,
            )
            BasicText(stringResource(Res.string.mochi_recording_elapsed, mochiRecordingTime(controller.elapsedSeconds)), style = style)
        }
    }
}

/**
 * Figma 727:945 / 727:980, the Result (81:3156) pattern: a header, the clip in a card of the photo's [aspect], the
 * time, then the primary `재생`/`일시정지`/`다시 보기`, `저장` and `공유` side by side, and the secondary `닫기`. A
 * two-pane window puts the clip on the left and the rest in a 340dp column. Show it as a full-size sibling above the
 * editor, outside the recorded photo, so the editor keeps its zoom and editing state. `닫기` goes through
 * closePreview(), which deletes the temporary clip and returns to the same edit; a saved copy stays in the photo
 * library. An iOS swipe does nothing here; Android back asks first for an unsaved clip (UX-059). A save or share failure shows for 4 seconds in the notice style at the bottom of the clip.
 */
@Composable
internal fun MochiRecordingResult(
    controller: MochiRecordingController,
    aspect: Float?,
    modifier: Modifier = Modifier,
    resultBanner: @Composable (visible: Boolean) -> Unit = {},
) {
    val playback = controller.preview
    if (playback == null) {
        // Warm the result banner at the same width while the editor is open.
        Box(
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = ResultHorizontalPadding),
        ) {
            resultBanner(false)
        }
        return
    }
    val actions = controller.clipActions
    val notice = actions?.notice
    notice?.let {
        LaunchedEffect(it) {
            delay(4.seconds)
            actions.dismiss(it)
        }
    }
    RecordingResultContent(
        playback.state,
        aspect,
        ClipExport(actions?.save ?: MochiClipSave.Saved, actions?.sharing ?: true, notice?.issue?.message),
        playback::toggle,
        controller::saveClip,
        controller::shareClip,
        controller::closePreview,
        modifier,
        { resultBanner(true) },
    ) {
        MochiClipPlayer(playback, Modifier.fillMaxSize())
    }
}

/** What the save and share buttons show: [notice] is the message of the last failure, while it shows. */
private data class ClipExport(
    val save: MochiClipSave,
    val sharing: Boolean,
    val notice: StringResource?,
)

@Composable
private fun RecordingResultContent(
    state: MochiPlaybackState,
    aspect: Float?,
    export: ClipExport,
    onToggle: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    resultBanner: @Composable () -> Unit = {},
    player: @Composable () -> Unit,
) {
    val screen =
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .semantics { isTraversalGroup = true }
            .pointerInput(Unit) {
                // Own empty-space hits so they cannot reach the editor beneath this overlay.
                awaitPointerEventScope {
                    while (true) awaitPointerEvent()
                }
            }.windowInsetsPadding(WindowInsets.safeDrawing)
    val card = @Composable { cardModifier: Modifier ->
        Box {
            ClipCard(state, aspect, cardModifier, player)
            export.notice?.let {
                Box(Modifier.matchParentSize().padding(12.dp), contentAlignment = Alignment.BottomCenter) { NoticeSnackbar(it) }
            }
        }
    }
    val actions = @Composable { ResultActions(state, export, onToggle, onSave, onShare, onClose) }
    if (isTwoPane()) {
        Row(screen.padding(16.dp), Arrangement.spacedBy(16.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { card(Modifier) }
            Box(Modifier.width(340.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    ResultHeader()
                    actions()
                }
            }
        }
        return
    }
    Column(
        screen.padding(top = 32.dp, start = ResultHorizontalPadding, end = ResultHorizontalPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        resultBanner()
        ResultHeader()
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            card(Modifier.widthIn(max = 384.dp))
        }
        actions()
    }
}

/** The clip in a 12dp card with a 1dp line, kept at [aspect] (the recorded photo) and fitted to the space. */
@Composable
private fun ClipCard(
    state: MochiPlaybackState,
    aspect: Float?,
    modifier: Modifier = Modifier,
    player: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val ratio = aspect?.takeIf { it.isFinite() && it > 0f } ?: 1f
    Box(
        modifier
            .aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 1f)
            .clip(shape)
            .border(1.dp, CardLine, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (state.status == MochiPlaybackStatus.Failed) {
            BasicText(
                stringResource(Res.string.mochi_recording_playback_failed),
                Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = recordingText(14, align = TextAlign.Center),
            )
        } else {
            player()
        }
    }
}

@Composable
private fun ResultHeader() {
    Column(Modifier.padding(16.dp, 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // Figma 727:947: a #161616 badge with the lime check.
        Box(Modifier.size(48.dp).background(BadgeFill, CircleShape), contentAlignment = Alignment.Center) {
            Image(
                painterResource(Res.drawable.ic_check),
                null,
                Modifier.size(20.dp, 15.dp),
                colorFilter = ColorFilter.tint(IcecColors.NeonLime),
            )
        }
        BasicText(
            stringResource(Res.string.mochi_recording_result_title),
            Modifier.padding(top = 16.dp).semantics { heading() },
            style = recordingText(22, weight = FontWeight.Bold, align = TextAlign.Center),
        )
    }
}

/**
 * The time row, the lime primary playback button, `저장` and `공유` in one row (two buttons stay 120dp or wider at a
 * 320dp window), and the dark secondary `닫기`, each 56dp or taller. `저장` is off while it saves and becomes a lasting
 * `저장됨` after success; `공유` is off while the share sheet opens. Deviation from Figma 727:945 / 727:980: the time
 * row has no `다시 보기` text action, because the primary button already becomes `다시 보기` when the clip ends, and one
 * replay action per state avoids a duplicate.
 */
@Composable
private fun ResultActions(
    state: MochiPlaybackState,
    export: ClipExport,
    onToggle: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        Modifier.widthIn(max = 384.dp).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterHorizontally,
    ) {
        BasicText(
            stringResource(
                Res.string.mochi_recording_playback_time,
                mochiRecordingTime(state.positionMillis / 1_000),
                mochiRecordingTime(state.durationMillis / 1_000),
            ),
            Modifier.heightIn(min = 48.dp).padding(vertical = 14.dp),
            style = recordingText(14, IcecColors.MutedSlate, FontWeight.Medium),
        )
        val ended = state.status == MochiPlaybackStatus.Ended
        val (label, glyph) =
            when {
                state.isPlaying -> Res.string.mochi_recording_pause to Glyph.Pause
                ended -> Res.string.mochi_recording_replay to Glyph.Replay
                else -> Res.string.mochi_recording_play to Glyph.Play
            }
        val available = state.status == MochiPlaybackStatus.Ready || ended
        ResultButton(label, glyph, if (available) IcecColors.NeonLime else SecondaryFill, Color.Black, available, onToggle)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            val saved = export.save == MochiClipSave.Saved
            // Figma 734:777: the disabled `저장됨` is a raised #161616 button with a #333333 line and #A8A8A8 content.
            ResultButton(
                if (saved) Res.string.mochi_recording_saved else Res.string.mochi_recording_save,
                if (saved) Glyph.Check else Glyph.Save,
                if (saved) BadgeFill else SecondaryFill,
                if (saved) IcecColors.MutedSlate else Color.White,
                export.save == MochiClipSave.Ready,
                onSave,
                Modifier.weight(1f),
                border = if (saved) CardLine else null,
                disabledContent = if (saved) IcecColors.MutedSlate else Color.Gray,
            )
            ResultButton(
                Res.string.mochi_recording_share,
                Glyph.Share,
                SecondaryFill,
                Color.White,
                !export.sharing,
                onShare,
                Modifier.weight(1f),
            )
        }
        // UX-057: Close waits while the clip saves.
        ResultButton(
            Res.string.mochi_recording_close,
            Glyph.Close,
            SecondaryFill,
            Color.White,
            export.save != MochiClipSave.Saving,
            onClose,
        )
    }
}

@Composable
private fun ResultButton(
    label: StringResource,
    glyph: Glyph,
    fill: Color,
    content: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    border: Color? = null,
    disabledContent: Color = Color.Gray,
) {
    val color = if (enabled) content else disabledContent
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(fill)
            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        Alignment.CenterVertically,
    ) {
        GlyphIcon(glyph, color)
        BasicText(stringResource(label), style = recordingText(16, color, FontWeight.Bold, TextAlign.Center))
    }
}

private enum class Glyph { Play, Pause, Replay, Close, Save, Share, Check }

/** 16dp marks drawn in place: the editor has no play, pause or close drawables. */
@Composable
private fun GlyphIcon(
    glyph: Glyph,
    color: Color,
) {
    Canvas(Modifier.size(16.dp)) {
        val w = size.width
        val stroke = 2.dp.toPx()
        when (glyph) {
            Glyph.Play -> {
                drawPath(
                    Path().apply {
                        moveTo(w * 0.25f, w * 0.15f)
                        lineTo(w * 0.85f, w * 0.5f)
                        lineTo(w * 0.25f, w * 0.85f)
                        close()
                    },
                    color,
                )
            }

            Glyph.Pause -> {
                drawLine(color, Offset(w * 0.33f, w * 0.18f), Offset(w * 0.33f, w * 0.82f), stroke * 1.4f, StrokeCap.Round)
                drawLine(color, Offset(w * 0.67f, w * 0.18f), Offset(w * 0.67f, w * 0.82f), stroke * 1.4f, StrokeCap.Round)
            }

            Glyph.Replay -> {
                drawArc(
                    color,
                    -60f,
                    300f,
                    false,
                    Offset(w * 0.15f, w * 0.15f),
                    Size(w * 0.7f, w * 0.7f),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
                drawPath(
                    Path().apply {
                        moveTo(w * 0.62f, w * 0.05f)
                        lineTo(w * 0.92f, w * 0.2f)
                        lineTo(w * 0.66f, w * 0.38f)
                        close()
                    },
                    color,
                )
            }

            Glyph.Close -> {
                drawLine(color, Offset(w * 0.2f, w * 0.2f), Offset(w * 0.8f, w * 0.8f), stroke, StrokeCap.Round)
                drawLine(color, Offset(w * 0.8f, w * 0.2f), Offset(w * 0.2f, w * 0.8f), stroke, StrokeCap.Round)
            }

            // A down arrow into a tray.
            Glyph.Save -> {
                drawLine(color, Offset(w * 0.5f, w * 0.1f), Offset(w * 0.5f, w * 0.62f), stroke, StrokeCap.Round)
                drawLine(color, Offset(w * 0.28f, w * 0.42f), Offset(w * 0.5f, w * 0.64f), stroke, StrokeCap.Round)
                drawLine(color, Offset(w * 0.72f, w * 0.42f), Offset(w * 0.5f, w * 0.64f), stroke, StrokeCap.Round)
                drawLine(color, Offset(w * 0.12f, w * 0.88f), Offset(w * 0.88f, w * 0.88f), stroke, StrokeCap.Round)
            }

            // An up arrow out of an open box.
            Glyph.Share -> {
                drawLine(color, Offset(w * 0.5f, w * 0.08f), Offset(w * 0.5f, w * 0.6f), stroke, StrokeCap.Round)
                drawLine(color, Offset(w * 0.3f, w * 0.28f), Offset(w * 0.5f, w * 0.08f), stroke, StrokeCap.Round)
                drawLine(color, Offset(w * 0.7f, w * 0.28f), Offset(w * 0.5f, w * 0.08f), stroke, StrokeCap.Round)
                drawPath(
                    Path().apply {
                        moveTo(w * 0.32f, w * 0.44f)
                        lineTo(w * 0.15f, w * 0.44f)
                        lineTo(w * 0.15f, w * 0.92f)
                        lineTo(w * 0.85f, w * 0.92f)
                        lineTo(w * 0.85f, w * 0.44f)
                        lineTo(w * 0.68f, w * 0.44f)
                    },
                    color,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }

            Glyph.Check -> {
                drawPath(
                    Path().apply {
                        moveTo(w * 0.15f, w * 0.52f)
                        lineTo(w * 0.4f, w * 0.76f)
                        lineTo(w * 0.86f, w * 0.26f)
                    },
                    color,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
    }
}

@Composable
private fun recordingText(
    size: Int,
    color: Color = Color.White,
    weight: FontWeight = FontWeight.SemiBold,
    align: TextAlign = TextAlign.Unspecified,
): TextStyle = TextStyle(color, size.sp, weight, fontFamily = Pretendard(), textAlign = align)

internal fun mochiRecordingTime(seconds: Long): String {
    val time = seconds.coerceAtLeast(0)
    return (time / 60).toString().padStart(2, '0') + ":" + (time % 60).toString().padStart(2, '0')
}

private val RecordRed = Color(0xFFEF4444)
private val RecordLabelRed = Color(0xFFF87171)
private val CardLine = Color(0xFF333333)
private val SecondaryFill = Color(0xFF2A2A2A)
private val BadgeFill = Color(0xFF161616)
private val ResultHorizontalPadding = 16.dp

@Preview
@Composable
private fun MochiRecordingActionPreview() {
    Row(Modifier.background(Color.Black), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RecordingAction(MochiRecordingPhase.Idle, true, {}, {}, true)
        RecordingAction(MochiRecordingPhase.Recording, false, {}, {}, true)
    }
}

@Preview
@Composable
private fun MochiRecordingResultPreview() {
    RecordingResultContent(
        MochiPlaybackState(MochiPlaybackStatus.Ready, durationMillis = 12_000),
        0.8f,
        ClipExport(MochiClipSave.Ready, false, null),
        {},
        {},
        {},
        {},
    ) {}
}

@Preview(widthDp = 320, heightDp = 640)
@Composable
private fun MochiRecordingResultSavedPreview() {
    RecordingResultContent(
        MochiPlaybackState(MochiPlaybackStatus.Ended, durationMillis = 12_000, positionMillis = 12_000),
        1.33f,
        ClipExport(MochiClipSave.Saved, false, Res.string.editor_error_permission),
        {},
        {},
        {},
        {},
    ) {}
}

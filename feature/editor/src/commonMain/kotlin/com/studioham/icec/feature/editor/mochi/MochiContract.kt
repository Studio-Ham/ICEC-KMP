package com.studioham.icec.feature.editor.mochi

// The mochi elastic contract: docs/specs/mochi-elastic.md 2절. In-app play only: nothing here saves or exports.

/** Labels: 칠하기 (Mask) / 당기기 (Deform). */
enum class MochiToolMode { Mask, Deform }

enum class MaskBrushTool { Brush, Eraser }

/** The non-blocking Snackbar notices. */
enum class MochiNotice {
    /** 사진을 불러올 수 없습니다 */
    ImageLoadFailed,

    /** 변형할 수 있는 불투명 영역이 없습니다 */
    FullyTransparentImage,

    /** 먼저 움직일 영역을 칠해 주세요 */
    PaintAreaFirst,

    /** 인식된 얼굴이 없습니다. 브러시로 영역을 직접 칠해 주세요. */
    AutoFaceNoFace,

    /** 얼굴을 자동으로 찾지 못했습니다. 브러시로 영역을 직접 칠해 주세요. */
    AutoFaceFailed,

    /** 칠한 영역이 튕기고 원래 모양으로 돌아왔습니다 */
    ElasticPullDone,

    /** 칠한 영역을 당겼다 원래 모양으로 되돌렸습니다 */
    ElasticPullDoneReduced,
}

/** Low-frequency screen state. The 60/120fps simulation lives outside it, so frames never re-emit it. */
data class MochiUiState(
    val imageLoaded: Boolean = false,
    val imageLoadFailed: Boolean = false,
    val hasTransparency: Boolean = false,
    val isFullyTransparent: Boolean = false,
    val toolMode: MochiToolMode = MochiToolMode.Mask,
    val maskTool: MaskBrushTool = MaskBrushTool.Brush,
    /** 0.03f..0.20f of the short side. */
    val brushRadiusRatio: Float = 0.08f,
    /** Some raw mask byte is above 0. */
    val hasRawMask: Boolean = false,
    /** Some original point passes the grab predicate (spec 4.2절). */
    val hasGrabbableMask: Boolean = false,
    val autoMaskLoading: Boolean = false,
    val canUndoMask: Boolean = false,
    val canRedoMask: Boolean = false,
    val reduceMotion: Boolean = false,
    /** `편집을 취소하시겠습니까?`: back with a painted area or an active recording. */
    val exitDialog: Boolean = false,
) {
    val canEnterDeform: Boolean get() = imageLoaded && !isFullyTransparent && hasGrabbableMask
    val canClearMask: Boolean get() = imageLoaded && hasRawMask && !autoMaskLoading
    val canAccessibilityPaintCenter: Boolean
        get() = imageLoaded && !isFullyTransparent && toolMode == MochiToolMode.Mask && !autoMaskLoading
    val canAccessibilityElasticPull: Boolean get() = canEnterDeform && toolMode == MochiToolMode.Deform
}

/** Every user and lifecycle event. `u`/`v` are 0f..1f on the shown photo. */
sealed interface MochiIntent {
    data class SelectToolMode(
        val mode: MochiToolMode,
    ) : MochiIntent

    data class MaskStrokeStart(
        val u: Float,
        val v: Float,
    ) : MochiIntent

    data class MaskStrokeMove(
        val u: Float,
        val v: Float,
    ) : MochiIntent

    data object MaskStrokeEnd : MochiIntent

    data object MaskStrokeCancel : MochiIntent

    data class SelectMaskTool(
        val tool: MaskBrushTool,
    ) : MochiIntent

    data class ChangeBrushSize(
        val ratio: Float,
    ) : MochiIntent

    data object RunAutoFaceMask : MochiIntent

    data object ClearMaskAll : MochiIntent

    data object UndoMask : MochiIntent

    data object RedoMask : MochiIntent

    /** [pointer]: the finger id; each finger holds its own region (spec 8절). */
    data class DeformDragStart(
        val u: Float,
        val v: Float,
        val pointer: Long = SOLO_POINTER,
    ) : MochiIntent

    data class DeformDragMove(
        val u: Float,
        val v: Float,
        val pointer: Long = SOLO_POINTER,
    ) : MochiIntent

    /** Releases the region of finger [pointer] only. */
    data class DeformDragEnd(
        val pointer: Long = SOLO_POINTER,
    ) : MochiIntent

    /** Releases every finger: a cancelled touch stream or a mode change. */
    data object DeformDragCancel : MochiIntent

    /**
     * Top back or system back. [recordingActive]: a recording is preparing, running or finishing. A painted area or an
     * active recording opens the exit dialog; otherwise the screen exits at once.
     */
    data class RequestBack(
        val recordingActive: Boolean = false,
    ) : MochiIntent

    /** The dialog's `나가기`: the screen has stopped and deleted any recording; exit to the palette. */
    data object ConfirmExit : MochiIntent

    /** The dialog's `계속 편집`: close the dialog only; a recording goes on. */
    data object KeepEditing : MochiIntent

    data object OnBackground : MochiIntent

    data object OnForeground : MochiIntent

    data class UpdateReduceMotion(
        val enabled: Boolean,
    ) : MochiIntent

    data object AccessibilityPaintCenterMask : MochiIntent

    data object AccessibilityTriggerElasticPull : MochiIntent
}

sealed interface MochiEffect {
    data object ExitToPalette : MochiEffect

    data class ShowNotice(
        val notice: MochiNotice,
    ) : MochiEffect
}

/** Mesh cells (spec 4.1절). Vertex indices become `Short` in `Vertices`, so the vertex count stays at most 32,767. */
internal data class MeshSpec(
    val cols: Int,
    val rows: Int,
) {
    init {
        require(cols > 0 && rows > 0 && (cols + 1L) * (rows + 1) <= Short.MAX_VALUE) { "Mesh $cols x $rows" }
    }

    val vertexCount: Int get() = (cols + 1) * (rows + 1)
}

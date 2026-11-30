package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.unit.IntSize
import com.studioham.icec.feature.editor.SaveError
import com.studioham.icec.media.SaveResolutionCap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// The mochi deformation contract: docs/specs/mochi-deformation.md (중간 인터페이스, 3절 MeshSpec, 9절 저장).

enum class MochiToolMode { Deform, Mask }

enum class MaskBrushTool { Brush, Eraser }

data class MochiParams(
    /** 0f..1f. The deformation strength; the default is 50%. */
    val intensity: Float = 0.5f,
    /** 0.12f..0.30f of the short side. The area one pin moves. */
    val radiusRatio: Float = 0.20f,
)

/** A pin the user dragged and left on the photo. It keeps the drag before the soft clamp, so the parameters can grow back. */
internal data class PinnedDeformPoint(
    /** 0f..1f on the upright original. */
    val originU: Float,
    /** 0f..1f on the upright original. */
    val originV: Float,
    /** Physics space (short side = 1), before the soft clamp. */
    val rawDeltaX: Float,
    /** Physics space (short side = 1), before the soft clamp. */
    val rawDeltaY: Float,
)

/** The non-blocking Snackbar notices (D6). */
enum class MochiNotice {
    /** 투명 배경은 흰색으로 저장됩니다 */
    TransparentBackgroundWhite,

    /** 변형할 수 있는 불투명 영역이 없습니다 */
    FullyTransparentImage,

    /** 사진 크기가 커서 해상도를 조정해 저장합니다 */
    WillDownscaleOnSave,

    /** 사진을 불러올 수 없습니다 */
    ImageLoadFailed,

    /** 최대 8곳까지 변형할 수 있습니다 */
    MaxPinnedPointsReached,

    /** 인식된 얼굴이 없습니다. 브러시로 영역을 직접 칠해 주세요. */
    AutoFaceNoFace,

    /** 얼굴을 자동으로 찾지 못했습니다. 브러시로 영역을 직접 칠해 주세요. */
    AutoFaceFailed,
}

/** Low-frequency screen state. The 60/120fps simulation lives outside it, so frames never re-emit it. */
data class MochiUiState(
    val imageLoaded: Boolean = false,
    val imageLoadFailed: Boolean = false,
    val hasTransparency: Boolean = false,
    val isFullyTransparent: Boolean = false,
    val willDownscaleOnSave: Boolean = false,
    val toolMode: MochiToolMode = MochiToolMode.Deform,
    val maskTool: MaskBrushTool = MaskBrushTool.Brush,
    /** 0.03f..0.20f of the short side. */
    val brushRadiusRatio: Float = 0.08f,
    /** False: the whole photo deforms. True: only the painted area deforms. */
    val hasCustomMask: Boolean = false,
    /** Some point can take a pin: opaque and, with a custom mask, painted (AC-18). */
    val hasGrabbablePoint: Boolean = false,
    val autoMaskLoading: Boolean = false,
    val params: MochiParams = MochiParams(),
    /** 0..8. A pin inside a fixed area stays counted (D4). */
    val pinnedPointCount: Int = 0,
    val isComparingOriginal: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val saving: Boolean = false,
    val showExitDialog: Boolean = false,
    val saveError: SaveError? = null,
    /** Counts failed saves, so the screen restarts the Snackbar timer even when the same error comes back at once. */
    val saveFailures: Int = 0,
    val reduceMotion: Boolean = false,
) {
    val canResetDeform: Boolean
        get() = (pinnedPointCount > 0 || params != MochiParams()) && !saving && !autoMaskLoading

    val canSave: Boolean
        get() = pinnedPointCount >= 1 && !saving && !autoMaskLoading && imageLoaded && !isFullyTransparent

    val hasUnsavedChanges: Boolean
        get() = pinnedPointCount >= 1 || hasCustomMask

    val canCompareOriginal: Boolean
        get() = pinnedPointCount >= 1 && !saving && !autoMaskLoading

    val canClearMask: Boolean
        get() = hasCustomMask && !autoMaskLoading && !saving

    val canAccessibilityAddCenterDeform: Boolean
        get() = imageLoaded && hasGrabbablePoint && !isFullyTransparent && !saving && !autoMaskLoading
}

/** Every user and lifecycle event. `u`/`v` are 0f..1f on the shown photo. */
sealed interface MochiIntent {
    data class SelectToolMode(
        val mode: MochiToolMode,
    ) : MochiIntent

    data class DeformDragStart(
        val u: Float,
        val v: Float,
    ) : MochiIntent

    data class DeformDragMove(
        val u: Float,
        val v: Float,
    ) : MochiIntent

    data object DeformDragEnd : MochiIntent

    data object DeformDragCancel : MochiIntent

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

    data class PreviewParams(
        val params: MochiParams,
    ) : MochiIntent

    data class CommitParams(
        val params: MochiParams,
    ) : MochiIntent

    data object ToggleCompareOriginal : MochiIntent

    data object Undo : MochiIntent

    data object Redo : MochiIntent

    data object ResetDeform : MochiIntent

    data object ClickSave : MochiIntent

    data object RetrySave : MochiIntent

    data object OpenPermissionSettings : MochiIntent

    data object DismissSaveError : MochiIntent

    data object RequestBack : MochiIntent

    data object ConfirmExit : MochiIntent

    data object DismissExitDialog : MochiIntent

    data object OnBackground : MochiIntent

    data object OnForeground : MochiIntent

    data class UpdateReduceMotion(
        val enabled: Boolean,
    ) : MochiIntent

    data object AccessibilityAddCenterDeform : MochiIntent

    /** The screen owns the zoom and resets it itself; the view model ignores this intent. */
    data object AccessibilityResetZoom : MochiIntent
}

sealed interface MochiEffect {
    /** Saved as a new photo with [savedPhotoId]; the original is unchanged. */
    data class Saved(
        val savedPhotoId: String,
    ) : MochiEffect

    data object ExitToPalette : MochiEffect

    data class ShowNotice(
        val notice: MochiNotice,
    ) : MochiEffect

    data object OpenAppSettings : MochiEffect
}

/** Mesh cells (spec 3절). Vertex indices become `Short` in `Vertices`, so the vertex count stays at most 32,767. */
internal data class MeshSpec(
    val cols: Int,
    val rows: Int,
) {
    init {
        require(cols > 0 && rows > 0 && (cols + 1L) * (rows + 1) <= Short.MAX_VALUE) { "Mesh $cols x $rows" }
    }

    val vertexCount: Int get() = (cols + 1) * (rows + 1)
}

/**
 * The mesh frozen at [MochiIntent.ClickSave] (spec 9절 ClickSave step 1), so the save renders what the screen showed.
 *
 * [displacementUv] holds `(du, dv)` per vertex, row-major over `mesh.vertexCount` vertices, in 0f..1f photo units.
 * Vertex `(c, r)` moves from `(c / cols, r / rows)` to that point plus its offset. A zero offset keeps the vertex on
 * its texel, so a fixed area saves unchanged (AC-12). [maskWeights], with a custom mask, is the blurred mask
 * (`maskWidth` wide, row-major unsigned bytes); the save keeps the original wherever it is 0. The constructor is
 * internal; only the type is public, for the `renderForSave` parameter of the public `MochiEditViewModel`.
 */
class MochiSaveSnapshot internal constructor(
    internal val mesh: MeshSpec,
    internal val displacementUv: FloatArray,
    internal val maskWeights: ByteArray? = null,
    internal val maskWidth: Int = 0,
)

/** Decides the save decode size from the header size and the device cap (spec 9절, D5·D8). */
internal object SaveResolutionPolicy {
    /** [saveMaxSidePx] goes to `PhotoLibrary.decode`; `Int.MAX_VALUE` keeps the original size. */
    data class Resolution(
        val saveMaxSidePx: Int,
        val willDownscale: Boolean,
    )

    fun resolve(
        dimensions: IntSize?,
        cap: SaveResolutionCap,
    ): Resolution {
        // Size unknown: cap the decode, but never announce a downscale that may not happen.
        if (dimensions == null) return Resolution(cap.maxLongSidePx, willDownscale = false)
        val longSide = max(dimensions.width, dimensions.height)
        val pixels = dimensions.width.toLong() * dimensions.height
        val pixelScale = if (pixels > cap.maxPixels) sqrt(cap.maxPixels.toDouble() / pixels) else 1.0
        // longSide * min(pixelScale, sideScale), without dividing by longSide, so the side cap stays exactly 4096.
        val side = min(longSide * pixelScale, cap.maxLongSidePx.toDouble())
        return if (side < longSide) {
            Resolution(side.toInt().coerceAtLeast(1), willDownscale = true)
        } else {
            Resolution(Int.MAX_VALUE, willDownscale = false)
        }
    }
}

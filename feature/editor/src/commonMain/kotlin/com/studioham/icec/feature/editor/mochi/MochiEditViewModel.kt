package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studioham.icec.face.FaceDetector
import com.studioham.icec.feature.editor.saveOrError
import com.studioham.icec.media.PhotoLibrary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

// The mochi screen logic: docs/specs/mochi-deformation.md 중간 인터페이스, 7절, 8절, 9절.

private const val PREVIEW_PX = 2048
private const val MAX_UNDO = 20

/** The accessibility pin pulls up by half the pin radius (physics space). */
private const val CENTER_PULL = 0.5f

/**
 * One Undo step (AC-10). An entry whose mask did not change shares the previous [mask] array, so 20 steps stay
 * under 5MB. A null [mask] is the empty mask: the whole photo deforms.
 */
private data class UndoEntry(
    val pins: List<PinnedDeformPoint>,
    val params: MochiParams,
    val mask: ByteArray?,
)

/**
 * The mochi deformation screen (Wiki 모찌 이미지 변형): drag pins, an optional mask, Undo, and a still JPEG save.
 *
 * [state] holds the low-frequency UI state; [simulation] holds the 60/120fps buffers, so a frame never re-emits
 * [state] (spec 7절). Each Undo step, the last committed edit, lives in [history]; a drag, a stroke or a slider
 * drag in progress is not in it until it ends.
 */
class MochiEditViewModel(
    private val photoId: String,
    private val library: PhotoLibrary,
    private val faceDetector: FaceDetector,
    private val faceDetectTimeout: Duration = 10.seconds,
    private val renderForSave: (source: ImageBitmap, snapshot: MochiSaveSnapshot) -> ImageBitmap = ::renderMochiOffscreen,
) : ViewModel() {
    private val _state = MutableStateFlow(MochiUiState())
    val state: StateFlow<MochiUiState> = _state.asStateFlow()

    private val _effects = Channel<MochiEffect>(Channel.BUFFERED)
    val effects: Flow<MochiEffect> = _effects.receiveAsFlow()

    /** Null until the photo loads; set before `imageLoaded` turns true. */
    internal var simulation: MochiSimulationState? = null
        private set

    private var history = UndoEntry(emptyList(), MochiParams(), null)
    private val undoStack = ArrayDeque<UndoEntry>()
    private val redoStack = ArrayDeque<UndoEntry>()
    private var stroking = false
    private var foreground = true
    private var saveMaxSidePx = Int.MAX_VALUE

    init {
        viewModelScope.launch { load() }
    }

    fun onIntent(intent: MochiIntent) {
        when (intent) {
            is MochiIntent.SelectToolMode -> {
                selectToolMode(intent.mode)
            }

            is MochiIntent.DeformDragStart -> {
                deformDragStart(intent.u, intent.v)
            }

            is MochiIntent.DeformDragMove -> {
                // The engine ignores a non-finite finger.
                simulation?.physics?.drag(intent.u, intent.v)
            }

            MochiIntent.DeformDragEnd -> {
                deformDragEnd()
            }

            MochiIntent.DeformDragCancel -> {
                simulation?.let(::cancelGesture)
            }

            is MochiIntent.MaskStrokeStart -> {
                if (intent.u.isFinite() && intent.v.isFinite()) maskStrokeStart(intent.u, intent.v)
            }

            is MochiIntent.MaskStrokeMove -> {
                if (intent.u.isFinite() && intent.v.isFinite()) maskStrokeMove(intent.u, intent.v)
            }

            MochiIntent.MaskStrokeEnd -> {
                maskStrokeEnd()
            }

            MochiIntent.MaskStrokeCancel -> {
                simulation?.let(::cancelGesture)
            }

            is MochiIntent.SelectMaskTool -> {
                if (editable() != null) _state.update { it.copy(maskTool = intent.tool) }
            }

            is MochiIntent.ChangeBrushSize -> {
                // coerceIn keeps a NaN, and the slider's rounded percent throws on it.
                if (editable() != null && intent.ratio.isFinite()) {
                    _state.update { it.copy(brushRadiusRatio = intent.ratio.coerceIn(0.03f, 0.20f)) }
                }
            }

            MochiIntent.RunAutoFaceMask -> {
                runAutoFaceMask()
            }

            MochiIntent.ClearMaskAll -> {
                clearMaskAll()
            }

            is MochiIntent.PreviewParams -> {
                if (intent.params.isFinite()) previewParams(intent.params)
            }

            is MochiIntent.CommitParams -> {
                if (intent.params.isFinite()) commitParams(intent.params)
            }

            MochiIntent.ToggleCompareOriginal -> {
                if (_state.value.canCompareOriginal) _state.update { it.copy(isComparingOriginal = !it.isComparingOriginal) }
            }

            MochiIntent.Undo -> {
                move(undoStack, redoStack)
            }

            MochiIntent.Redo -> {
                move(redoStack, undoStack)
            }

            MochiIntent.ResetDeform -> {
                resetDeform()
            }

            MochiIntent.ClickSave -> {
                save()
            }

            MochiIntent.RetrySave -> {
                onSaveErrorAction { save() }
            }

            MochiIntent.OpenPermissionSettings -> {
                onSaveErrorAction { _effects.trySend(MochiEffect.OpenAppSettings) }
            }

            MochiIntent.DismissSaveError -> {
                _state.update { it.copy(saveError = null) }
            }

            MochiIntent.RequestBack -> {
                requestBack()
            }

            MochiIntent.ConfirmExit -> {
                if (_state.value.showExitDialog) _effects.trySend(MochiEffect.ExitToPalette)
            }

            MochiIntent.DismissExitDialog -> {
                _state.update { it.copy(showExitDialog = false) }
            }

            MochiIntent.OnBackground -> {
                setForeground(false)
            }

            MochiIntent.OnForeground -> {
                setForeground(true)
            }

            is MochiIntent.UpdateReduceMotion -> {
                simulation?.physics?.reduceMotion = intent.enabled
                _state.update { it.copy(reduceMotion = intent.enabled) }
            }

            MochiIntent.AccessibilityAddCenterDeform -> {
                addCenterDeform()
            }

            // The canvas action resets the ZoomState it owns and never sends this intent (see MochiIntent).
            MochiIntent.AccessibilityResetZoom -> {
                Unit
            }
        }
    }

    /** Spec 6절-6, 9절: the preview, its alpha, and the save size from the header alone. */
    private suspend fun load() {
        val simulation =
            try {
                val image = library.decode(photoId, PREVIEW_PX)
                MochiSimulationState(image, withContext(Dispatchers.Default) { image.scanAlpha() })
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        if (simulation == null) {
            _state.update { it.copy(imageLoadFailed = true) }
            notice(MochiNotice.ImageLoadFailed)
            return
        }
        val resolution = SaveResolutionPolicy.resolve(library.dimensions(photoId), library.saveResolutionCap)
        saveMaxSidePx = resolution.saveMaxSidePx
        simulation.physics.reduceMotion = _state.value.reduceMotion
        simulation.isForeground = foreground
        this.simulation = simulation
        val alpha = simulation.alphaMap
        val fullyTransparent = alpha?.isFullyTransparent == true
        val transparent = alpha?.hasTransparency == true
        _state.update {
            it.copy(
                imageLoaded = true,
                hasGrabbablePoint = simulation.accessibilityPoint() != null,
                hasTransparency = transparent,
                isFullyTransparent = fullyTransparent,
                willDownscaleOnSave = resolution.willDownscale,
            )
        }
        if (fullyTransparent) {
            notice(MochiNotice.FullyTransparentImage)
        } else {
            if (transparent) notice(MochiNotice.TransparentBackgroundWhite)
            // Nothing saves without an opaque pixel, so only a savable photo hears about the downscale.
            if (resolution.willDownscale) notice(MochiNotice.WillDownscaleOnSave)
        }
    }

    /** The simulation when edits are allowed: loaded, not saving, no face detection running. */
    private fun editable(): MochiSimulationState? {
        val current = _state.value
        return if (current.saving || current.autoMaskLoading) null else simulation
    }

    private fun selectToolMode(mode: MochiToolMode) {
        val simulation = editable() ?: return
        if (mode == _state.value.toolMode) return
        cancelGesture(simulation)
        // Entering Mask ends the comparison (AC-11).
        _state.update { it.copy(toolMode = mode, isComparingOriginal = it.isComparingOriginal && mode == MochiToolMode.Deform) }
    }

    private fun deformDragStart(
        u: Float,
        v: Float,
    ) {
        val simulation = editable() ?: return
        val current = _state.value
        if (current.toolMode != MochiToolMode.Deform || current.isFullyTransparent || simulation.physics.dragIndex >= 0) return
        // A drag start ends the comparison (AC-11); the touched point is on the photo the screen showed.
        if (current.isComparingOriginal) _state.update { it.copy(isComparingOriginal = false) }
        val origin = simulation.grabPoint(u, v, current.isComparingOriginal) ?: return
        if (!simulation.physics.grab(origin.x, origin.y, u, v)) {
            notice(MochiNotice.MaxPinnedPointsReached) // AC-03: the 8 pins stay as they are.
            return
        }
        simulation.refresh()
    }

    private fun deformDragEnd() {
        val simulation = simulation?.takeIf { it.physics.dragIndex >= 0 } ?: return
        // A tap that never moved is cancelled and is no Undo step.
        if (simulation.physics.release()) record(history.copy(pins = simulation.physics.pins()))
        simulation.refresh()
    }

    private fun maskStrokeStart(
        u: Float,
        v: Float,
    ) {
        val simulation = editable() ?: return
        val current = _state.value
        if (current.toolMode != MochiToolMode.Mask || stroking) return
        // The mask lives on the original, under the deformed point the finger touches.
        val origin = simulation.toOriginal(u, v, current.isComparingOriginal)
        simulation.mask.beginStroke(origin.x, origin.y, current.brushRadiusRatio, current.maskTool)
        stroking = true
        simulation.flushMask()
    }

    private fun maskStrokeMove(
        u: Float,
        v: Float,
    ) {
        val simulation = simulation?.takeIf { stroking } ?: return
        val origin = simulation.toOriginal(u, v, _state.value.isComparingOriginal)
        simulation.mask.strokeTo(origin.x, origin.y)
        simulation.flushMask()
    }

    private fun maskStrokeEnd() {
        val simulation = simulation?.takeIf { stroking } ?: return
        stroking = false
        if (simulation.mask.endStroke()) record(history.copy(mask = simulation.maskCopy()))
    }

    /** Puts back the state from before an unfinished drag or stroke (second finger, background, any command). */
    private fun cancelGesture(simulation: MochiSimulationState) {
        if (stroking) {
            stroking = false
            simulation.mask.cancelStroke()
            simulation.flushMask()
        }
        if (simulation.physics.dragIndex >= 0) {
            simulation.physics.cancel()
            simulation.refresh()
        }
    }

    /** AC-08: on demand, 10 seconds at most; the result stays when the screen goes to the background (spec 8절). */
    private fun runAutoFaceMask() {
        val simulation = editable() ?: return
        cancelGesture(simulation)
        _state.update { it.copy(autoMaskLoading = true) }
        viewModelScope.launch {
            val faces =
                try {
                    withTimeoutOrNull(faceDetectTimeout) { faceDetector.detect(photoId) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            _state.update { it.copy(autoMaskLoading = false) }
            when {
                faces == null -> {
                    notice(MochiNotice.AutoFaceFailed)
                }

                faces.isEmpty() -> {
                    notice(MochiNotice.AutoFaceNoFace)
                }

                simulation.mask.fillFaces(faces) -> {
                    simulation.flushMask()
                    record(history.copy(mask = simulation.maskCopy()))
                }
            }
        }
    }

    private fun clearMaskAll() {
        val simulation = editable() ?: return
        if (!_state.value.canClearMask) return
        cancelGesture(simulation)
        simulation.mask.clear()
        simulation.flushMask()
        record(history.copy(mask = null))
    }

    /** A slider drag shows each value at once and records nothing (spec 7절 슬라이더 Undo 규칙). */
    private fun previewParams(params: MochiParams) {
        val simulation = editable() ?: return
        simulation.physics.params = params
        simulation.refresh()
        _state.update { it.copy(params = params) }
    }

    /**
     * The slider release, or an accessibility 10% step: one Undo step when the value differs from the committed one,
     * which is the value from before the slider drag.
     */
    private fun commitParams(params: MochiParams) {
        val simulation = editable() ?: return
        simulation.physics.params = params
        simulation.refresh()
        if (params != history.params) record(history.copy(params = params)) else _state.update { it.copy(params = params) }
    }

    /** Undo or Redo: restores pins, mask and params together; the mode and the zoom stay (AC-10). */
    private fun move(
        from: ArrayDeque<UndoEntry>,
        to: ArrayDeque<UndoEntry>,
    ) {
        val simulation = editable() ?: return
        val entry = from.removeLastOrNull() ?: return
        cancelGesture(simulation)
        to.addLast(history)
        val mask = entry.mask
        if (mask !== history.mask) {
            if (mask == null) simulation.mask.clear() else simulation.mask.restore(mask)
            simulation.flushMask()
        }
        simulation.physics.params = entry.params
        simulation.physics.restore(entry.pins)
        simulation.refresh()
        history = entry
        publish(endComparison = true)
    }

    /** Pins and params back to the defaults, the mask kept; one Undo step (AC-10). */
    private fun resetDeform() {
        val simulation = editable() ?: return
        if (!_state.value.canResetDeform) return
        cancelGesture(simulation)
        simulation.physics.params = MochiParams()
        simulation.physics.restore(emptyList())
        simulation.refresh()
        record(history.copy(pins = emptyList(), params = MochiParams()), endComparison = true)
    }

    /** AC-18: a pin without a drag, at the photo center or the grabbable point nearest it. */
    private fun addCenterDeform() {
        val simulation = editable() ?: return
        if (!_state.value.canAccessibilityAddCenterDeform) return
        val origin = simulation.accessibilityPoint() ?: return
        cancelGesture(simulation)
        _state.update { it.copy(isComparingOriginal = false) }
        val physics = simulation.physics
        // The finger only gives the drag its direction, so it starts on the origin.
        if (!physics.grab(origin.x, origin.y, origin.x, origin.y)) {
            notice(MochiNotice.MaxPinnedPointsReached)
            return
        }
        physics.drag(origin.x, origin.y - physics.radius * CENTER_PULL / physics.scaleY)
        physics.release()
        record(history.copy(pins = physics.pins()))
        simulation.refresh()
    }

    /** Spec 9절, AC-12, AC-15: saves what the screen shows, one save at a time, never with the exit dialog. */
    private fun save() {
        val current = _state.value
        if (current.showExitDialog || !current.canSave) return
        val simulation = simulation ?: return
        cancelGesture(simulation)
        val snapshot = simulation.deformer.snapshot()
        _state.update { it.copy(saving = true, saveError = null) }
        viewModelScope.launch {
            val error =
                saveOrError {
                    // UX-014: leaving the app keeps the whole save going, the decode and the render too.
                    val id =
                        library.keepAlive {
                            val result =
                                withContext(Dispatchers.Default) { renderForSave(library.decode(photoId, saveMaxSidePx), snapshot) }
                            library.save(result)
                        }
                    _effects.send(MochiEffect.Saved(id))
                }
            // UX-016: a failure keeps every edit and shows its Snackbar here.
            _state.update { it.copy(saving = false, saveError = error, saveFailures = it.saveFailures + if (error != null) 1 else 0) }
        }
    }

    /** A Snackbar action. The Snackbar hides behind the exit dialog, which keeps the error and ignores the action. */
    private fun onSaveErrorAction(action: () -> Unit) {
        if (_state.value.showExitDialog) return
        // Dismiss first, so a retry that fails at once keeps its new error.
        _state.update { it.copy(saveError = null) }
        action()
    }

    /** AC-01, AC-17: ask only when something changed. Saving blocks back (UX-014). */
    private fun requestBack() {
        val current = _state.value
        when {
            current.saving -> Unit
            !current.hasUnsavedChanges -> _effects.trySend(MochiEffect.ExitToPalette)
            else -> _state.update { it.copy(showExitDialog = true) }
        }
    }

    /** AC-16: the background cancels an unfinished gesture and stops the frame loop; saving and detection go on. */
    private fun setForeground(value: Boolean) {
        foreground = value
        val simulation = simulation ?: return
        if (!value) cancelGesture(simulation)
        simulation.isForeground = value
    }

    private fun record(
        entry: UndoEntry,
        endComparison: Boolean = false,
    ) {
        undoStack.addLast(history)
        if (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        history = entry
        publish(endComparison)
    }

    private fun publish(endComparison: Boolean) =
        _state.update {
            it.copy(
                params = history.params,
                pinnedPointCount = history.pins.size,
                hasCustomMask = history.mask != null,
                hasGrabbablePoint = simulation?.accessibilityPoint() != null,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                isComparingOriginal = it.isComparingOriginal && !endComparison,
            )
        }

    private fun MochiParams.isFinite() = intensity.isFinite() && radiusRatio.isFinite()

    private fun MochiSimulationState.maskCopy(): ByteArray? = if (mask.hasCustomMask) mask.copyPixels() else null

    private fun notice(notice: MochiNotice) {
        _effects.trySend(MochiEffect.ShowNotice(notice))
    }
}

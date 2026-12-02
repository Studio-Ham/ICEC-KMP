package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studioham.icec.face.FaceBounds
import com.studioham.icec.face.FaceDetector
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

// The mochi screen logic: docs/specs/mochi-elastic.md 2절, 4.6절, 4.7절, 7절, 8절.

private const val PREVIEW_PX = 2048
private const val MAX_UNDO = 20

/**
 * The mochi elastic screen (Wiki 모찌 이미지 변형): paint an area, pull it, and watch it spring back. Nothing is saved.
 *
 * [state] holds the low-frequency UI state; [simulation] holds the 60/120fps buffers, so a frame never re-emits
 * [state] (spec 3절). The mask Undo history holds whole mask copies; a null entry is the empty mask.
 */
class MochiEditViewModel(
    private val photoId: String,
    private val library: PhotoLibrary,
    private val faceDetector: FaceDetector,
    private val faceDetectTimeout: Duration = 10.seconds,
) : ViewModel() {
    private val _state = MutableStateFlow(MochiUiState())
    val state: StateFlow<MochiUiState> = _state.asStateFlow()

    private val _effects = Channel<MochiEffect>(Channel.BUFFERED)
    val effects: Flow<MochiEffect> = _effects.receiveAsFlow()

    /** Null until the photo loads; set before `imageLoaded` turns true. */
    internal var simulation: MochiSimulationState? = null
        private set

    private var committedMask: ByteArray? = null
    private val undoStack = ArrayDeque<ByteArray?>()
    private val redoStack = ArrayDeque<ByteArray?>()
    private var stroking = false
    private var foreground = true

    /** A face result that finished in the background, applied once on [MochiIntent.OnForeground]. */
    private var heldFaceResult: (() -> Unit)? = null

    /** The latest accessibility pull notice, sent once the springs come to rest (spec 4.7절). */
    private var pendingPullNotice: MochiNotice? = null

    init {
        viewModelScope.launch { load() }
    }

    fun onIntent(intent: MochiIntent) {
        when (intent) {
            is MochiIntent.SelectToolMode -> {
                selectToolMode(intent.mode)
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
                cancelStroke()
            }

            is MochiIntent.SelectMaskTool -> {
                if (simulation != null) _state.update { it.copy(maskTool = intent.tool) }
            }

            // coerceIn keeps a NaN, and the slider's rounded percent throws on it.
            is MochiIntent.ChangeBrushSize -> {
                if (simulation != null && intent.ratio.isFinite()) {
                    _state.update { it.copy(brushRadiusRatio = intent.ratio.coerceIn(0.03f, 0.20f)) }
                }
            }

            MochiIntent.RunAutoFaceMask -> {
                runAutoFaceMask()
            }

            MochiIntent.ClearMaskAll -> {
                clearMaskAll()
            }

            MochiIntent.UndoMask -> {
                if (_state.value.canUndoMask) move(undoStack, redoStack)
            }

            MochiIntent.RedoMask -> {
                if (_state.value.canRedoMask) move(redoStack, undoStack)
            }

            is MochiIntent.DeformDragStart -> {
                deformDragStart(intent.u, intent.v, intent.pointer)
            }

            // The engine ignores a non-finite finger; the next frame shows the move.
            is MochiIntent.DeformDragMove -> {
                simulation?.physics?.drag(intent.u, intent.v, intent.pointer)
            }

            is MochiIntent.DeformDragEnd -> {
                simulation?.let { if (it.physics.release(intent.pointer)) it.refresh() }
            }

            MochiIntent.DeformDragCancel -> {
                simulation?.let { if (it.physics.releaseAll()) it.refresh() }
            }

            is MochiIntent.RequestBack -> {
                requestBack(intent.recordingActive)
            }

            MochiIntent.ConfirmExit -> {
                _state.update { it.copy(exitDialog = false) }
                _effects.trySend(MochiEffect.ExitToPalette)
            }

            MochiIntent.KeepEditing -> {
                _state.update { it.copy(exitDialog = false) }
            }

            MochiIntent.OnBackground -> {
                setForeground(false)
            }

            MochiIntent.OnForeground -> {
                setForeground(true)
            }

            is MochiIntent.UpdateReduceMotion -> {
                simulation?.let {
                    it.physics.reduceMotion = intent.enabled
                    it.refresh()
                }
                _state.update { it.copy(reduceMotion = intent.enabled) }
            }

            MochiIntent.AccessibilityPaintCenterMask -> {
                paintCenter()
            }

            MochiIntent.AccessibilityTriggerElasticPull -> {
                elasticPull()
            }
        }
    }

    /** Spec 6절: the preview with its alpha, scanned off the main thread. */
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
        simulation.physics.reduceMotion = _state.value.reduceMotion
        simulation.isForeground = foreground
        simulation.onSettled = {
            pendingPullNotice?.let(::notice)
            pendingPullNotice = null
        }
        this.simulation = simulation
        val fullyTransparent = simulation.alphaMap?.isFullyTransparent == true
        _state.update {
            it.copy(
                imageLoaded = true,
                hasTransparency = simulation.alphaMap?.hasTransparency == true,
                isFullyTransparent = fullyTransparent,
            )
        }
        if (fullyTransparent) notice(MochiNotice.FullyTransparentImage)
    }

    /** The simulation when a mask edit may run: loaded, in Mask mode, and no face detection running (Δ7). */
    private fun maskEditable(): MochiSimulationState? {
        val current = _state.value
        return if (current.toolMode == MochiToolMode.Mask && !current.autoMaskLoading) simulation else null
    }

    private fun selectToolMode(mode: MochiToolMode) {
        val simulation = simulation ?: return
        val current = _state.value
        when {
            mode == MochiToolMode.Mask -> {
                pendingPullNotice = null
                simulation.clearActiveDeformImmediate()
                _state.update { it.copy(toolMode = mode) }
            }

            // Already pulling: nothing to do.
            current.toolMode == MochiToolMode.Deform -> {}

            // The committed mask decides; an unfinished stroke is put back first.
            current.canEnterDeform -> {
                cancelStroke()
                _state.update { it.copy(toolMode = mode) }
            }

            current.isFullyTransparent -> {
                notice(MochiNotice.FullyTransparentImage)
            }

            else -> {
                notice(MochiNotice.PaintAreaFirst)
            }
        }
    }

    private fun maskStrokeStart(
        u: Float,
        v: Float,
    ) {
        val simulation = maskEditable() ?: return
        if (stroking) return
        // Mask mode always shows the original mesh, so the shown point is the original point.
        simulation.mask.beginStroke(u, v, _state.value.brushRadiusRatio, _state.value.maskTool)
        stroking = true
        simulation.flushMask()
    }

    private fun maskStrokeMove(
        u: Float,
        v: Float,
    ) {
        val simulation = simulation?.takeIf { stroking } ?: return
        simulation.mask.strokeTo(u, v)
        simulation.flushMask()
    }

    private fun maskStrokeEnd() {
        val simulation = simulation?.takeIf { stroking } ?: return
        stroking = false
        if (simulation.mask.endStroke()) record(simulation)
    }

    /** Puts back the mask from before an unfinished stroke (second finger, background, a command). */
    private fun cancelStroke() {
        val simulation = simulation?.takeIf { stroking } ?: return
        stroking = false
        simulation.mask.cancelStroke()
        simulation.flushMask()
    }

    /** Spec 4.6절: on demand, 10 seconds at most; a result that finishes in the background waits for the foreground. */
    private fun runAutoFaceMask() {
        val simulation = maskEditable() ?: return
        if (_state.value.isFullyTransparent) return
        cancelStroke()
        _state.update { it.copy(autoMaskLoading = true, canUndoMask = false, canRedoMask = false) }
        viewModelScope.launch {
            val faces =
                try {
                    withTimeoutOrNull(faceDetectTimeout) { faceDetector.detect(photoId) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            val apply = { applyFaces(simulation, faces) }
            if (foreground) apply() else heldFaceResult = apply
        }
    }

    /** Adds the faces to the mask, whatever the mode; a running drag and the rebound go on (spec 4.6절). */
    private fun applyFaces(
        simulation: MochiSimulationState,
        faces: List<FaceBounds>?,
    ) {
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
                record(simulation)
                return
            }
        }
        publish(simulation)
    }

    private fun clearMaskAll() {
        val simulation = maskEditable() ?: return
        if (!_state.value.canClearMask) return
        cancelStroke()
        simulation.mask.clear()
        simulation.flushMask()
        record(simulation)
    }

    /** Undo or Redo of the mask; the zoom, the tool and the size stay. */
    private fun move(
        from: ArrayDeque<ByteArray?>,
        to: ArrayDeque<ByteArray?>,
    ) {
        val simulation = maskEditable() ?: return
        // An entry may be null, the empty mask, so the stack size decides.
        if (from.isEmpty()) return
        val mask = from.removeLast()
        cancelStroke()
        to.addLast(committedMask)
        committedMask = mask
        if (mask == null) simulation.mask.clear() else simulation.mask.restore(mask)
        simulation.flushMask()
        publish(simulation)
    }

    /** A release or a tap ([MochiIntent.DeformDragEnd]) starts the rebound of that finger's region only (spec 4.3절). */
    private fun deformDragStart(
        u: Float,
        v: Float,
        pointer: Long,
    ) {
        val simulation = simulation ?: return
        val current = _state.value
        if (current.toolMode != MochiToolMode.Deform || !current.canEnterDeform) return
        if (simulation.grab(u, v, pointer)) simulation.refresh()
    }

    /** Asks before a painted area or an active recording is lost; the dialog stops an open stroke and every grab. */
    private fun requestBack(recordingActive: Boolean) {
        if (!_state.value.hasRawMask && !recordingActive) {
            _effects.trySend(MochiEffect.ExitToPalette)
            return
        }
        cancelStroke()
        simulation?.let { if (it.physics.releaseAll()) it.refresh() }
        _state.update { it.copy(exitDialog = true) }
    }

    /** Spec 8절: the background puts back a stroke and drops every spring at once; face detection goes on. */
    private fun setForeground(value: Boolean) {
        foreground = value
        val simulation = simulation ?: return
        if (!value) {
            cancelStroke()
            pendingPullNotice = null
            simulation.clearActiveDeformImmediate()
        }
        simulation.isForeground = value
        if (value) {
            heldFaceResult?.invoke()
            heldFaceResult = null
        }
    }

    /** `중앙 영역 칠하기`: one brush stamp at the center, or at the passing pixel nearest it (spec 4.7절). */
    private fun paintCenter() {
        val simulation = maskEditable() ?: return
        if (!_state.value.canAccessibilityPaintCenter) return
        // Without an alpha channel every pixel passes, the center included.
        val point = if (simulation.alphaMap == null) Offset(0.5f, 0.5f) else simulation.alphaMap.paintCenter ?: return
        cancelStroke()
        simulation.mask.beginStroke(point.x, point.y, _state.value.brushRadiusRatio, MaskBrushTool.Brush)
        val changed = simulation.mask.endStroke()
        simulation.flushMask()
        if (changed) record(simulation)
    }

    /** `칠한 영역 당겼다 놓기`: a released spring at the center or the kept point nearest it (spec 4.7절). */
    private fun elasticPull() {
        val simulation = simulation ?: return
        val current = _state.value
        if (!current.canAccessibilityElasticPull) return
        val done = if (current.reduceMotion) MochiNotice.ElasticPullDoneReduced else MochiNotice.ElasticPullDone
        if (!simulation.pulse()) return
        simulation.refresh()
        // Reduce Motion adds no spring: at rest already, the notice goes at once; else it waits for the rest.
        if (simulation.physics.isActive) pendingPullNotice = done else notice(done)
    }

    /** One Undo step for the mask now in [simulation]; a new step empties Redo. */
    private fun record(simulation: MochiSimulationState) {
        undoStack.addLast(committedMask)
        if (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        committedMask = if (simulation.mask.hasRawMask) simulation.mask.copyPixels() else null
        publish(simulation)
    }

    private fun publish(simulation: MochiSimulationState) =
        _state.update {
            it.copy(
                hasRawMask = simulation.mask.hasRawMask,
                hasGrabbableMask = simulation.mask.hasGrabbableMask,
                canUndoMask = undoStack.isNotEmpty() && !it.autoMaskLoading,
                canRedoMask = redoStack.isNotEmpty() && !it.autoMaskLoading,
            )
        }

    private fun notice(notice: MochiNotice) {
        _effects.trySend(MochiEffect.ShowNotice(notice))
    }
}

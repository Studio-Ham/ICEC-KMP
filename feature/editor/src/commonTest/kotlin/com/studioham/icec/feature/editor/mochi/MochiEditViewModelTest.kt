package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.unit.IntSize
import com.studioham.icec.face.FaceBounds
import com.studioham.icec.face.FaceDetector
import com.studioham.icec.feature.editor.SaveError
import com.studioham.icec.feature.editor.mochi.MochiIntent.AccessibilityAddCenterDeform
import com.studioham.icec.feature.editor.mochi.MochiIntent.ChangeBrushSize
import com.studioham.icec.feature.editor.mochi.MochiIntent.ClearMaskAll
import com.studioham.icec.feature.editor.mochi.MochiIntent.ClickSave
import com.studioham.icec.feature.editor.mochi.MochiIntent.CommitParams
import com.studioham.icec.feature.editor.mochi.MochiIntent.ConfirmExit
import com.studioham.icec.feature.editor.mochi.MochiIntent.DeformDragCancel
import com.studioham.icec.feature.editor.mochi.MochiIntent.DeformDragEnd
import com.studioham.icec.feature.editor.mochi.MochiIntent.DeformDragMove
import com.studioham.icec.feature.editor.mochi.MochiIntent.DeformDragStart
import com.studioham.icec.feature.editor.mochi.MochiIntent.DismissExitDialog
import com.studioham.icec.feature.editor.mochi.MochiIntent.MaskStrokeCancel
import com.studioham.icec.feature.editor.mochi.MochiIntent.MaskStrokeEnd
import com.studioham.icec.feature.editor.mochi.MochiIntent.MaskStrokeMove
import com.studioham.icec.feature.editor.mochi.MochiIntent.MaskStrokeStart
import com.studioham.icec.feature.editor.mochi.MochiIntent.OnBackground
import com.studioham.icec.feature.editor.mochi.MochiIntent.OnForeground
import com.studioham.icec.feature.editor.mochi.MochiIntent.OpenPermissionSettings
import com.studioham.icec.feature.editor.mochi.MochiIntent.PreviewParams
import com.studioham.icec.feature.editor.mochi.MochiIntent.Redo
import com.studioham.icec.feature.editor.mochi.MochiIntent.RequestBack
import com.studioham.icec.feature.editor.mochi.MochiIntent.ResetDeform
import com.studioham.icec.feature.editor.mochi.MochiIntent.RetrySave
import com.studioham.icec.feature.editor.mochi.MochiIntent.RunAutoFaceMask
import com.studioham.icec.feature.editor.mochi.MochiIntent.SelectMaskTool
import com.studioham.icec.feature.editor.mochi.MochiIntent.SelectToolMode
import com.studioham.icec.feature.editor.mochi.MochiIntent.ToggleCompareOriginal
import com.studioham.icec.feature.editor.mochi.MochiIntent.Undo
import com.studioham.icec.feature.editor.mochi.MochiIntent.UpdateReduceMotion
import com.studioham.icec.media.PhotoLibrary
import com.studioham.icec.media.PhotoPage
import com.studioham.icec.media.SaveException
import com.studioham.icec.media.SaveResolutionCap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** MochiEditViewModel without native bitmaps (spec 테스트 전략, D10): a fake image, library, detector and save renderer. */
@OptIn(ExperimentalCoroutinesApi::class)
class MochiEditViewModelTest {
    // Standard, so the code after withContext(Default) comes back to the test thread in order.
    @BeforeTest fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun backLeavesAtOnceWithoutChangesAndAsksWithThem() =
        runTest {
            val screen = open()
            screen.send(RequestBack)
            assertEquals(listOf<MochiEffect>(MochiEffect.ExitToPalette), screen.effects) // AC-01

            screen.drag(0.3f, 0.5f)
            screen.send(RequestBack)
            assertTrue(screen.state.showExitDialog) // AC-17
            screen.send(DismissExitDialog)
            assertFalse(screen.state.showExitDialog)
            assertEquals(1, screen.state.pinnedPointCount)

            screen.send(RequestBack, ConfirmExit)
            assertEquals(listOf<MochiEffect>(MochiEffect.ExitToPalette, MochiEffect.ExitToPalette), screen.effects)
        }

    @Test
    fun aPhotoThatCannotLoadAllowsOnlyBack() =
        runTest {
            val screen = open(FakeLibrary(image = null))
            assertTrue(screen.state.imageLoadFailed)
            assertFalse(screen.state.imageLoaded)
            assertEquals(listOf(MochiNotice.ImageLoadFailed), screen.notices)
            assertFalse(screen.state.canAccessibilityAddCenterDeform) // AC-18

            screen.send(AccessibilityAddCenterDeform)
            screen.drag(0.5f, 0.5f)
            assertEquals(0, screen.state.pinnedPointCount)
            screen.send(RequestBack)
            assertEquals(MochiEffect.ExitToPalette, screen.effects.last())
        }

    @Test
    fun transparencyIsAnnouncedOnceAndTransparentPixelsDoNotGrab() =
        runTest {
            // AC-14: the left half is transparent.
            val partial = open(FakeLibrary(FakeImage(400, 300) { x, _ -> if (x < 200) 0 else 255 }))
            assertEquals(listOf(MochiNotice.TransparentBackgroundWhite), partial.notices)
            assertTrue(partial.state.hasTransparency)
            assertFalse(partial.state.isFullyTransparent)
            partial.drag(0.25f, 0.5f)
            assertEquals(0, partial.state.pinnedPointCount)
            partial.drag(0.75f, 0.5f)
            assertEquals(1, partial.state.pinnedPointCount)

            val empty = open(FakeLibrary(FakeImage(400, 300, size = IntSize(8000, 6000)) { _, _ -> 0 }))
            // Nothing can save, so the downscale notice stays away.
            assertEquals(listOf(MochiNotice.FullyTransparentImage), empty.notices)
            assertTrue(empty.state.isFullyTransparent)
            assertFalse(empty.state.canAccessibilityAddCenterDeform) // AC-18
            empty.drag(0.5f, 0.5f)
            empty.send(AccessibilityAddCenterDeform)
            assertEquals(0, empty.state.pinnedPointCount)
            assertFalse(empty.state.canSave)
        }

    @Test
    fun aPhotoOverTheCapIsAnnouncedAndSavesAtTheCap() =
        runTest {
            // AC-15: 8000 x 6000 is 48MP; the 12.6MP cap gives a long side of 4096.
            val library = FakeLibrary(FakeImage(400, 300, size = IntSize(8000, 6000)))
            val screen = open(library)
            assertTrue(screen.state.willDownscaleOnSave)
            assertEquals(listOf(MochiNotice.WillDownscaleOnSave), screen.notices)
            screen.drag(0.3f, 0.5f)
            screen.save()
            assertEquals(listOf(2048, 4096), library.decodeSizes)
            assertEquals(MochiEffect.Saved("new"), screen.effects.last())

            val small = FakeLibrary(FakeImage(400, 300, size = IntSize(4000, 3000)))
            val normal = open(small)
            assertFalse(normal.state.willDownscaleOnSave)
            assertTrue(normal.notices.isEmpty())
            normal.drag(0.3f, 0.5f)
            normal.save()
            assertEquals(listOf(2048, Int.MAX_VALUE), small.decodeSizes)
        }

    @Test
    fun pinsStopAtEightAndANearDragRegrabs() =
        runTest {
            val screen = open()
            val spots = listOf(0.2f, 0.4f, 0.6f, 0.8f).flatMap { u -> listOf(u to 0.3f, u to 0.7f) }
            spots.forEach { (u, v) -> screen.drag(u, v) }
            assertEquals(8, screen.state.pinnedPointCount) // AC-03
            val pins = screen.sim.physics.pins()

            screen.drag(0.5f, 0.5f) // a 9th new spot
            assertEquals(8, screen.state.pinnedPointCount)
            assertEquals(pins, screen.sim.physics.pins())
            assertEquals(MochiNotice.MaxPinnedPointsReached, screen.notices.last())

            // AC-04: within half the radius of the first pin.
            screen.drag(0.21f, 0.31f, du = 0f, dv = 0.05f)
            val moved = screen.sim.physics.pins()
            assertEquals(8, screen.state.pinnedPointCount)
            assertEquals(pins[0].rawDeltaY + 0.05f, moved[0].rawDeltaY, 1e-5f)
            assertEquals(pins.drop(1), moved.drop(1))
        }

    @Test
    fun framesMoveTheMeshWithoutReemittingTheUiState() =
        runTest {
            val screen = open()
            val sim = screen.sim
            val emissions = mutableListOf<MochiUiState>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { screen.viewModel.state.toList(emissions) }
            assertFalse(sim.runsFrameLoop)

            screen.send(DeformDragStart(0.5f, 0.5f), DeformDragMove(0.55f, 0.5f))
            assertTrue(sim.runsFrameLoop)
            val tick = sim.frameTick
            sim.frame(0)
            sim.frame(FRAME_NANOS)
            assertTrue(sim.maxShift() > 0f) // AC-02: the first frame that steps moves the mesh
            var t = FRAME_NANOS
            repeat(60) { i ->
                screen.send(DeformDragMove(0.55f + i * 0.001f, 0.5f))
                t += FRAME_NANOS
                sim.frame(t)
            }
            assertTrue(sim.frameTick > tick)
            assertEquals(1, emissions.size) // only the initial value

            screen.send(DeformDragEnd)
            assertEquals(2, emissions.size) // the pin count
            var frames = 0
            while (sim.runsFrameLoop && frames++ < 600) {
                t += FRAME_NANOS
                sim.frame(t)
            }
            assertFalse(sim.isPhysicsActive) // AC-05: settled, 0fps
            assertEquals(2, emissions.size)
        }

    @Test
    fun undoKeepsTwentyStepsAndANewEditClearsRedo() =
        runTest {
            val screen = open()
            repeat(21) { screen.send(CommitParams(MochiParams(intensity = (it + 1) / 100f))) }
            repeat(20) { screen.send(Undo) }
            assertFalse(screen.state.canUndo) // AC-10: the 21st step dropped the oldest
            assertEquals(MochiParams(intensity = 0.01f), screen.state.params)
            assertEquals(0.01f, screen.sim.physics.params.intensity)
            assertTrue(screen.state.canRedo)

            screen.send(Redo)
            assertEquals(0.02f, screen.state.params.intensity)
            screen.send(CommitParams(MochiParams(intensity = 0.9f)))
            assertFalse(screen.state.canRedo)
        }

    @Test
    fun resetKeepsTheMaskAndUndoRestoresEverythingButTheMode() =
        runTest {
            val screen = open()
            screen.send(UpdateReduceMotion(true))
            screen.drag(0.3f, 0.5f, du = 0.05f)
            val tuned = MochiParams(intensity = 0.8f, radiusRatio = 0.25f)
            screen.send(CommitParams(tuned))
            screen.send(SelectToolMode(MochiToolMode.Mask), MaskStrokeStart(0.8f, 0.5f), MaskStrokeMove(0.85f, 0.5f), MaskStrokeEnd)
            assertTrue(screen.state.hasCustomMask)
            val pins = screen.sim.physics.pins()
            val painted = screen.sim.mask.nonZeroPixels

            screen.send(SelectToolMode(MochiToolMode.Deform), ResetDeform)
            assertEquals(0, screen.state.pinnedPointCount) // AC-10
            assertEquals(MochiParams(), screen.state.params)
            assertTrue(screen.state.hasCustomMask)
            assertFalse(screen.state.canResetDeform)

            screen.send(Undo)
            assertEquals(1, screen.state.pinnedPointCount)
            assertEquals(pins, screen.sim.physics.pins())
            assertEquals(tuned, screen.state.params)
            assertEquals(tuned, screen.sim.physics.params)

            screen.send(Undo) // the stroke
            assertFalse(screen.state.hasCustomMask)
            assertEquals(0, screen.sim.mask.nonZeroPixels)
            assertEquals(MochiToolMode.Deform, screen.state.toolMode)
            screen.send(Redo)
            assertEquals(painted, screen.sim.mask.nonZeroPixels)
        }

    @Test
    fun aSliderDragRecordsOneStepOnRelease() =
        runTest {
            val screen = open()
            screen.send(UpdateReduceMotion(true))
            screen.drag(0.3f, 0.5f, du = 0.1f)
            val shift = screen.sim.shiftAt(0.3f, 0.5f)

            screen.send(PreviewParams(MochiParams(intensity = 0.2f)), PreviewParams(MochiParams(intensity = 0f)))
            assertEquals(MochiParams(intensity = 0f), screen.state.params)
            assertTrue(screen.sim.shiftAt(0.3f, 0.5f) < shift) // AC-11: the raw drag re-clamps at once
            screen.send(CommitParams(MochiParams(intensity = 0f)))

            screen.send(Undo) // one step for the whole slider drag
            assertEquals(MochiParams(), screen.state.params)
            assertEquals(1, screen.state.pinnedPointCount)
            assertEquals(shift, screen.sim.shiftAt(0.3f, 0.5f), 1e-6f)
            screen.send(Undo)
            assertEquals(0, screen.state.pinnedPointCount)

            screen.send(Redo, Redo)
            screen.send(PreviewParams(MochiParams(intensity = 0.7f)), CommitParams(MochiParams(intensity = 0f)))
            screen.send(Undo) // back where the drag started: nothing was recorded
            assertEquals(MochiParams(), screen.state.params)

            screen.send(Redo, CommitParams(MochiParams(intensity = 0.1f))) // an accessibility 10% step
            screen.send(Undo)
            assertEquals(MochiParams(intensity = 0f), screen.state.params)
        }

    @Test
    fun theComparisonEndsOnItsFiveTriggers() =
        runTest {
            val screen = open()
            screen.send(ToggleCompareOriginal)
            assertFalse(screen.state.isComparingOriginal) // no pin, nothing to compare
            screen.drag(0.3f, 0.5f)
            screen.drag(0.7f, 0.5f)

            fun compare() {
                screen.send(ToggleCompareOriginal)
                assertTrue(screen.state.isComparingOriginal)
            }

            compare()
            screen.send(ToggleCompareOriginal)
            assertFalse(screen.state.isComparingOriginal)

            compare()
            screen.send(DeformDragStart(0.5f, 0.2f))
            assertFalse(screen.state.isComparingOriginal)
            screen.send(DeformDragCancel)

            compare()
            screen.send(SelectToolMode(MochiToolMode.Mask))
            assertFalse(screen.state.isComparingOriginal)
            screen.send(SelectToolMode(MochiToolMode.Deform))

            compare()
            screen.send(Undo)
            assertFalse(screen.state.isComparingOriginal)

            compare()
            screen.send(Redo)
            assertFalse(screen.state.isComparingOriginal)

            compare()
            screen.send(ResetDeform)
            assertFalse(screen.state.isComparingOriginal)
        }

    @Test
    fun aMaskKeepsPinsInFixedAreasWithoutMovingThem() =
        runTest {
            val screen = open()
            val sim = screen.sim
            screen.send(UpdateReduceMotion(true))
            screen.drag(0.25f, 0.5f, du = 0.05f)
            assertTrue(sim.shiftAt(0.25f, 0.5f) > 0.01f)

            screen.send(SelectToolMode(MochiToolMode.Mask), MaskStrokeStart(0.8f, 0.5f), MaskStrokeEnd)
            assertTrue(screen.state.hasCustomMask)
            assertEquals(1, screen.state.pinnedPointCount) // D4: the pin stays
            assertEquals(0f, sim.shiftAt(0.25f, 0.5f)) // and moves nothing

            // A fixed area grabs nothing: no new pin, no regrab.
            val pins = sim.physics.pins()
            screen.send(SelectToolMode(MochiToolMode.Deform))
            screen.drag(0.25f, 0.5f)
            screen.drag(0.5f, 0.2f)
            assertEquals(pins, sim.physics.pins())

            screen.send(ClearMaskAll)
            assertFalse(screen.state.hasCustomMask)
            assertTrue(sim.shiftAt(0.25f, 0.5f) > 0.01f)
        }

    @Test
    fun unfinishedDragsAndStrokesCancelToTheStateBefore() =
        runTest {
            val screen = open()
            val sim = screen.sim
            screen.send(SelectToolMode(MochiToolMode.Mask), MaskStrokeStart(0.5f, 0.5f), MaskStrokeMove(0.6f, 0.5f))
            assertTrue(sim.mask.nonZeroPixels > 0)
            screen.send(MaskStrokeCancel, MaskStrokeEnd) // AC-06: a second finger
            assertEquals(0, sim.mask.nonZeroPixels)
            assertFalse(screen.state.hasCustomMask)

            screen.send(SelectToolMode(MochiToolMode.Deform), DeformDragStart(0.5f, 0.5f), DeformDragMove(0.6f, 0.5f))
            sim.frame(0)
            sim.frame(FRAME_NANOS)
            screen.send(DeformDragCancel, DeformDragEnd)
            assertEquals(0, sim.physics.pinCount)
            assertEquals(0f, sim.maxShift())
            assertFalse(screen.state.canUndo)
        }

    @Test
    fun faceDetectionBlocksInputUntilItsMaskArrives() =
        runTest {
            val faces = CompletableDeferred<List<FaceBounds>>()
            var calls = 0
            val screen =
                open(
                    detector = {
                        calls++
                        faces.await()
                    },
                )
            val sim = screen.sim
            screen.send(UpdateReduceMotion(true))
            screen.drag(0.3f, 0.5f) // a pin, so compare, save and reset would be allowed
            screen.send(SelectToolMode(MochiToolMode.Mask), RunAutoFaceMask)
            runCurrent()
            val loading = screen.state
            assertTrue(loading.autoMaskLoading)
            assertFalse(loading.canCompareOriginal)
            assertFalse(loading.canSave)
            assertFalse(loading.canResetDeform)
            assertFalse(loading.canClearMask)
            assertFalse(loading.canAccessibilityAddCenterDeform) // AC-18
            val pins = sim.physics.pins()

            screen.send(
                SelectToolMode(MochiToolMode.Deform),
                MaskStrokeStart(0.5f, 0.5f),
                MaskStrokeMove(0.6f, 0.5f),
                MaskStrokeEnd,
                SelectMaskTool(MaskBrushTool.Eraser),
                ChangeBrushSize(0.15f),
                RunAutoFaceMask,
                ClearMaskAll,
                ToggleCompareOriginal,
                Undo,
                Redo,
                ResetDeform,
                PreviewParams(MochiParams(intensity = 0.9f)),
                CommitParams(MochiParams(intensity = 0.9f)),
                ClickSave,
                AccessibilityAddCenterDeform,
            )
            assertEquals(loading, screen.state)
            assertEquals(1, calls)
            assertEquals(0, sim.mask.nonZeroPixels)
            assertEquals(pins, sim.physics.pins())
            assertEquals(MochiParams(), sim.physics.params)

            screen.send(RequestBack) // still allowed
            assertTrue(screen.state.showExitDialog)
            screen.send(DismissExitDialog)

            faces.complete(listOf(FaceBounds(0.4f, 0.3f, 0.6f, 0.7f)))
            runCurrent()
            assertFalse(screen.state.autoMaskLoading) // AC-08
            assertTrue(screen.state.hasCustomMask)
            assertTrue(screen.state.canUndo)
            assertEquals(MochiToolMode.Mask, screen.state.toolMode)
            assertTrue(sim.mask.weightAt(0.5f, 0.5f) > 0.5f)
            screen.send(Undo)
            assertFalse(screen.state.hasCustomMask)
        }

    @Test
    fun noFaceAFailureAndTenSecondsKeepTheMaskAndTheMode() =
        runTest {
            var detect: suspend () -> List<FaceBounds> = { emptyList() }
            val screen = open(detector = { detect() })
            screen.send(SelectToolMode(MochiToolMode.Mask), MaskStrokeStart(0.2f, 0.2f), MaskStrokeEnd)
            val painted = screen.sim.mask.nonZeroPixels

            screen.send(RunAutoFaceMask)
            runCurrent()
            assertEquals(MochiNotice.AutoFaceNoFace, screen.notices.last())

            detect = { error("detector") }
            screen.send(RunAutoFaceMask)
            runCurrent()
            assertEquals(MochiNotice.AutoFaceFailed, screen.notices.last())

            detect = { awaitCancellation() }
            screen.send(RunAutoFaceMask)
            advanceTimeBy(9.seconds)
            runCurrent()
            assertTrue(screen.state.autoMaskLoading)
            advanceTimeBy(2.seconds)
            runCurrent()
            assertFalse(screen.state.autoMaskLoading)
            assertEquals(MochiNotice.AutoFaceFailed, screen.notices.last())
            assertEquals(3, screen.notices.size)

            assertEquals(MochiToolMode.Mask, screen.state.toolMode)
            assertEquals(painted, screen.sim.mask.nonZeroPixels)
            assertTrue(screen.state.hasCustomMask)
        }

    @Test
    fun saveErrorsKeepTheEditAndRecover() =
        runTest {
            val library = FakeLibrary(saveFailure = SaveException.NoSpace())
            val snapshots = mutableListOf<MochiSaveSnapshot>()
            val screen =
                open(library) { source, snapshot ->
                    snapshots += snapshot
                    source
                }
            screen.send(ClickSave)
            assertFalse(screen.state.saving) // AC-12: no pin, nothing to save
            screen.send(UpdateReduceMotion(true))
            screen.drag(0.3f, 0.5f, du = 0.05f)
            assertTrue(screen.state.canSave)

            screen.save()
            assertEquals(SaveError.NoSpace, screen.state.saveError) // AC-15
            assertEquals(1, screen.state.pinnedPointCount)
            // The save renders the mesh the screen shows.
            assertEquals(
                screen.sim.deformer.displacementUv
                    .toList(),
                snapshots.single().displacementUv.toList(),
            )

            library.saveFailure = SaveException.NoPermission()
            screen.save()
            assertEquals(SaveError.NoPermission, screen.state.saveError)
            screen.send(OpenPermissionSettings)
            assertEquals(MochiEffect.OpenAppSettings, screen.effects.last())
            assertNull(screen.state.saveError)

            library.saveFailure = IllegalStateException("encoder")
            screen.save()
            assertEquals(SaveError.Failed, screen.state.saveError)
            assertEquals(3, screen.state.saveFailures)

            library.saveFailure = null
            screen.send(RetrySave)
            screen.viewModel.state.first { !it.saving }
            assertEquals(MochiEffect.Saved("new"), screen.effects.last())
            assertNull(screen.state.saveError)
            assertEquals(1, screen.state.pinnedPointCount)
        }

    @Test
    fun theExitDialogIgnoresSavesAndKeepsTheError() =
        runTest {
            val library = FakeLibrary(saveFailure = IllegalStateException("encoder"))
            val screen = open(library)
            screen.drag(0.3f, 0.5f)
            screen.save()

            screen.send(RequestBack)
            library.saveFailure = null
            screen.send(RetrySave, ClickSave, OpenPermissionSettings) // AC-15: all ignored behind the dialog
            assertFalse(screen.state.saving)
            assertEquals(SaveError.Failed, screen.state.saveError)
            assertEquals(2, library.decodeSizes.size)
            assertFalse(screen.effects.contains(MochiEffect.OpenAppSettings))

            screen.send(DismissExitDialog, RetrySave)
            screen.viewModel.state.first { !it.saving }
            assertEquals(MochiEffect.Saved("new"), screen.effects.last())
        }

    @Test
    fun savingBlocksEditsAndGoesOnInTheBackground() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val library = FakeLibrary(saveGate = gate)
            val screen = open(library)
            screen.drag(0.3f, 0.5f)
            screen.send(ClickSave)
            assertTrue(screen.state.saving)
            assertFalse(screen.state.canAccessibilityAddCenterDeform) // AC-18

            screen.send(ClickSave, RequestBack, OnBackground, AccessibilityAddCenterDeform)
            screen.drag(0.7f, 0.5f)
            assertTrue(screen.state.saving) // AC-16: the background keeps the save
            assertFalse(screen.state.showExitDialog)
            assertEquals(1, screen.state.pinnedPointCount)

            gate.complete(Unit)
            screen.viewModel.state.first { !it.saving }
            screen.send(OnForeground)
            assertEquals(listOf(2048, 4096), library.decodeSizes) // one save; an unknown size decodes at the cap
            assertEquals(1, screen.effects.count { it is MochiEffect.Saved })
        }

    @Test
    fun theBackgroundStopsTheFrameLoopAndCancelsTheGesture() =
        runTest {
            val screen = open()
            val sim = screen.sim
            screen.send(DeformDragStart(0.3f, 0.5f), DeformDragMove(0.4f, 0.5f))
            sim.frame(0)
            sim.frame(FRAME_NANOS)
            screen.send(DeformDragEnd) // the spring still moves
            assertTrue(sim.runsFrameLoop)

            screen.send(OnBackground)
            assertFalse(sim.runsFrameLoop) // AC-16: 0fps
            assertTrue(sim.isPhysicsActive)
            screen.send(OnForeground)
            assertTrue(sim.runsFrameLoop) // the spring resumes

            screen.send(DeformDragStart(0.7f, 0.5f), DeformDragMove(0.8f, 0.5f), OnBackground, DeformDragEnd)
            assertEquals(1, sim.physics.pinCount)
            assertEquals(1, screen.state.pinnedPointCount)
            screen.send(Undo)
            assertFalse(screen.state.canUndo) // the cancelled drag left no step
        }

    @Test
    fun theAccessibilityActionAddsACenterPin() =
        runTest {
            val screen = open()
            assertTrue(screen.state.canAccessibilityAddCenterDeform)
            screen.send(AccessibilityAddCenterDeform)
            assertEquals(1, screen.state.pinnedPointCount) // AC-18: a deformation without a drag
            assertTrue(screen.state.canSave)
            val pin =
                screen.sim.physics
                    .pins()
                    .single()
            assertEquals(0.5f, pin.originU, 1e-4f)
            assertTrue(pin.rawDeltaY < 0f)
            screen.send(Undo)
            assertEquals(0, screen.state.pinnedPointCount)
        }

    @Test
    fun theAccessibilityPinTakesTheGrabbablePointNearestTheCenter() =
        runTest {
            // AC-18: a transparent center gives the pin to the nearest opaque point (x = 220 of 400).
            val hole = open(FakeLibrary(FakeImage(400, 300) { x, _ -> if (x in 120 until 220) 0 else 255 }))
            assertTrue(hole.state.canAccessibilityAddCenterDeform)
            hole.send(AccessibilityAddCenterDeform)
            assertEquals(1, hole.state.pinnedPointCount)
            val pin =
                hole.sim.physics
                    .pins()
                    .single()
            assertEquals(220.5f / 400, pin.originU, 0.003f)
            assertEquals(0.5f, pin.originV, 0.01f)

            // A center outside the painted area: the pin goes to the nearest painted point.
            val masked = open()
            masked.send(SelectToolMode(MochiToolMode.Mask), MaskStrokeStart(0.85f, 0.5f), MaskStrokeEnd)
            assertTrue(masked.state.canAccessibilityAddCenterDeform)
            masked.send(AccessibilityAddCenterDeform)
            assertEquals(1, masked.state.pinnedPointCount)
            val origin =
                masked.sim.physics
                    .pins()
                    .single()
            assertTrue(masked.sim.mask.weightAt(origin.originU, origin.originV) >= MIN_WEIGHT)
            assertTrue(origin.originU in 0.6f..0.85f, "nearest painted point ${origin.originU}")

            // Paint over transparent pixels only: nothing can move, so the action goes away.
            val none = open(FakeLibrary(FakeImage(400, 300) { x, _ -> if (x < 200) 0 else 255 }))
            none.send(SelectToolMode(MochiToolMode.Mask), MaskStrokeStart(0.2f, 0.5f), MaskStrokeEnd)
            assertTrue(none.state.hasCustomMask)
            assertFalse(none.state.canAccessibilityAddCenterDeform)
            none.send(AccessibilityAddCenterDeform)
            assertEquals(0, none.state.pinnedPointCount)
            none.send(ClearMaskAll)
            assertTrue(none.state.canAccessibilityAddCenterDeform)
        }

    @Test
    fun theAccessibilityPinFindsAnOpaqueLineThinnerThanTheMap() =
        runTest {
            // N01: only the column x = 500 of 2048 px is opaque; the 512px map samples x = 498 and 502.
            val screen = open(FakeLibrary(FakeImage(2048, 512) { x, _ -> if (x == 500) 255 else 0 }))
            assertTrue(screen.state.canAccessibilityAddCenterDeform)
            screen.send(AccessibilityAddCenterDeform)
            assertEquals(1, screen.state.pinnedPointCount)
            val pin =
                screen.sim.physics
                    .pins()
                    .single()
            assertEquals(500.5f / 2048, pin.originU, 1e-4f)
            assertEquals(0.5f, pin.originV, 0.01f)
        }

    @Test
    fun aThinOpaqueAreaGrabs() =
        runTest {
            // AC-14: only the column x = 0 of 2048 px is opaque; the 512px alpha map samples past it.
            val screen = open(FakeLibrary(FakeImage(2048, 512) { x, _ -> if (x == 0) 255 else 0 }))
            assertFalse(screen.state.isFullyTransparent)
            screen.drag(0.0002f, 0.5f)
            assertEquals(1, screen.state.pinnedPointCount)
            screen.drag(0.5f, 0.5f)
            assertEquals(1, screen.state.pinnedPointCount)
        }

    @Test
    fun nonFiniteInputLeavesTheEditAsItWas() =
        runTest {
            val screen = open()
            screen.drag(0.3f, 0.5f)
            val pins = screen.sim.physics.pins()

            screen.send(DeformDragStart(0.3f, 0.5f), DeformDragMove(Float.NaN, 0.5f), DeformDragEnd)
            screen.send(PreviewParams(MochiParams(intensity = Float.NaN)), CommitParams(MochiParams(radiusRatio = Float.NaN)))
            screen.send(
                SelectToolMode(MochiToolMode.Mask),
                MaskStrokeStart(Float.NaN, 0.5f),
                MaskStrokeMove(0.5f, Float.NaN),
                MaskStrokeEnd,
            )
            // The slider shows the size as a rounded percent; a NaN there throws.
            screen.send(ChangeBrushSize(Float.NaN), ChangeBrushSize(Float.POSITIVE_INFINITY))

            assertEquals(0.08f, screen.state.brushRadiusRatio)
            assertEquals(pins, screen.sim.physics.pins())
            assertEquals(MochiParams(), screen.state.params)
            assertFalse(screen.state.hasCustomMask)
            assertTrue(
                screen.sim.deformer.displacementUv
                    .all { it.isFinite() },
            )
        }

    @Test
    fun theSaveKeepsTheAppAliveFromDecodeToTheLibrary() =
        runTest {
            val library = FakeLibrary()
            val screen = open(library)
            screen.drag(0.3f, 0.5f)
            screen.save()
            // The load decodes once; the save decodes, renders and writes inside one keepAlive.
            assertEquals(listOf("decode", "begin", "decode", "save", "end"), library.calls)
        }

    private class Screen(
        val viewModel: MochiEditViewModel,
        val effects: List<MochiEffect>,
    ) {
        val state get() = viewModel.state.value
        val sim get() = checkNotNull(viewModel.simulation)
        val notices get() = effects.filterIsInstance<MochiEffect.ShowNotice>().map { it.notice }

        fun send(vararg intents: MochiIntent) = intents.forEach(viewModel::onIntent)

        fun drag(
            u: Float,
            v: Float,
            du: Float = 0.02f,
            dv: Float = 0f,
        ) = send(DeformDragStart(u, v), DeformDragMove(u + du, v + dv), DeformDragEnd)

        /** Saves and waits for the result; the render runs on `Dispatchers.Default`. */
        suspend fun save() {
            send(ClickSave)
            viewModel.state.first { !it.saving }
        }
    }

    private suspend fun TestScope.open(
        library: FakeLibrary = FakeLibrary(),
        detector: FaceDetector = FaceDetector { emptyList() },
        render: (ImageBitmap, MochiSaveSnapshot) -> ImageBitmap = { source, _ -> source },
    ): Screen {
        val viewModel = MochiEditViewModel("1", library, detector, renderForSave = render)
        val effects = mutableListOf<MochiEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(effects) }
        viewModel.state.first { it.imageLoaded || it.imageLoadFailed }
        return Screen(viewModel, effects)
    }

    private fun MochiSimulationState.maxShift() = deformer.displacementUv.maxOf { abs(it) }

    /** The shift of the mesh vertex nearest (u, v), in photo units. */
    private fun MochiSimulationState.shiftAt(
        u: Float,
        v: Float,
    ): Float {
        val mesh = deformer.mesh
        val k = (v * mesh.rows).roundToInt() * (mesh.cols + 1) + (u * mesh.cols).roundToInt()
        return hypot(deformer.displacementUv[2 * k], deformer.displacementUv[2 * k + 1])
    }

    /** A pixel-less image; [alpha] gives each pixel's alpha, or null for no alpha channel. [size] is the original size. */
    private class FakeImage(
        override val width: Int,
        override val height: Int,
        val size: IntSize? = null,
        private val alpha: ((x: Int, y: Int) -> Int)? = null,
    ) : ImageBitmap {
        override val colorSpace = ColorSpaces.Srgb
        override val hasAlpha get() = alpha != null
        override val config = ImageBitmapConfig.Argb8888

        override fun readPixels(
            buffer: IntArray,
            startX: Int,
            startY: Int,
            width: Int,
            height: Int,
            bufferOffset: Int,
            stride: Int,
        ) {
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val a = alpha?.invoke(startX + x, startY + y) ?: 255
                    buffer[bufferOffset + y * stride + x] = (a shl 24) or 0xFFFFFF
                }
            }
        }

        override fun prepareToDraw() = Unit
    }

    private class FakeLibrary(
        private val image: FakeImage? = FakeImage(400, 300),
        var saveFailure: Exception? = null,
        private val saveGate: CompletableDeferred<Unit>? = null,
    ) : PhotoLibrary {
        val decodeSizes = mutableListOf<Int>()
        val calls = mutableListOf<String>()

        override val saveResolutionCap = SaveResolutionCap(maxPixels = 12_600_000L, maxLongSidePx = 4096)

        override suspend fun photos(
            offset: Int,
            limit: Int,
        ) = PhotoPage(emptyList(), null, 0)

        override suspend fun isReadable(id: String) = true

        override suspend fun thumbnail(
            id: String,
            sizePx: Int,
        ) = null

        override suspend fun preview(
            id: String,
            maxSidePx: Int,
        ) = null

        override suspend fun original(id: String): ImageBitmap = error("the mochi screen decodes")

        override suspend fun dimensions(id: String) = image?.size

        override suspend fun decode(
            id: String,
            maxSidePx: Int,
        ): ImageBitmap {
            decodeSizes += maxSidePx
            calls += "decode"
            return image ?: error("unreadable")
        }

        override suspend fun <T> keepAlive(block: suspend () -> T): T {
            calls += "begin"
            try {
                return block()
            } finally {
                calls += "end"
            }
        }

        override suspend fun save(image: ImageBitmap): String {
            calls += "save"
            saveGate?.await()
            saveFailure?.let { throw it }
            return "new"
        }
    }

    private companion object {
        const val FRAME_NANOS = 16_666_667L
    }
}

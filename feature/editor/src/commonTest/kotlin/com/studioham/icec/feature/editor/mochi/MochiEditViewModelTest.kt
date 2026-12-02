package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.lifecycle.ViewModelStore
import com.studioham.icec.face.FaceBounds
import com.studioham.icec.face.FaceDetector
import com.studioham.icec.feature.editor.mochi.MochiIntent.AccessibilityPaintCenterMask
import com.studioham.icec.feature.editor.mochi.MochiIntent.AccessibilityTriggerElasticPull
import com.studioham.icec.feature.editor.mochi.MochiIntent.ChangeBrushSize
import com.studioham.icec.feature.editor.mochi.MochiIntent.ClearMaskAll
import com.studioham.icec.feature.editor.mochi.MochiIntent.ConfirmExit
import com.studioham.icec.feature.editor.mochi.MochiIntent.DeformDragCancel
import com.studioham.icec.feature.editor.mochi.MochiIntent.DeformDragEnd
import com.studioham.icec.feature.editor.mochi.MochiIntent.DeformDragMove
import com.studioham.icec.feature.editor.mochi.MochiIntent.DeformDragStart
import com.studioham.icec.feature.editor.mochi.MochiIntent.KeepEditing
import com.studioham.icec.feature.editor.mochi.MochiIntent.MaskStrokeCancel
import com.studioham.icec.feature.editor.mochi.MochiIntent.MaskStrokeEnd
import com.studioham.icec.feature.editor.mochi.MochiIntent.MaskStrokeMove
import com.studioham.icec.feature.editor.mochi.MochiIntent.MaskStrokeStart
import com.studioham.icec.feature.editor.mochi.MochiIntent.OnBackground
import com.studioham.icec.feature.editor.mochi.MochiIntent.OnForeground
import com.studioham.icec.feature.editor.mochi.MochiIntent.RedoMask
import com.studioham.icec.feature.editor.mochi.MochiIntent.RequestBack
import com.studioham.icec.feature.editor.mochi.MochiIntent.RunAutoFaceMask
import com.studioham.icec.feature.editor.mochi.MochiIntent.SelectMaskTool
import com.studioham.icec.feature.editor.mochi.MochiIntent.SelectToolMode
import com.studioham.icec.feature.editor.mochi.MochiIntent.UndoMask
import com.studioham.icec.feature.editor.mochi.MochiIntent.UpdateReduceMotion
import com.studioham.icec.feature.editor.mochi.MochiToolMode.Deform
import com.studioham.icec.feature.editor.mochi.MochiToolMode.Mask
import com.studioham.icec.media.PhotoLibrary
import com.studioham.icec.media.PhotoPage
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
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** MochiEditViewModel without native bitmaps: a fake image, library and detector (docs/specs/mochi-elastic.md 테스트 계획). */
@OptIn(ExperimentalCoroutinesApi::class)
class MochiEditViewModelTest {
    // Standard, so the code after withContext(Default) comes back to the test thread in order.
    @BeforeTest fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun entryStartsInPaintWithAnEmptyMask() =
        runTest {
            val library = FakeLibrary()
            val screen = open(library)
            with(screen.state) {
                assertEquals(Mask, toolMode) // AC-01
                assertEquals(MaskBrushTool.Brush, maskTool)
                assertFalse(hasRawMask)
                assertFalse(hasGrabbableMask)
                assertFalse(canEnterDeform)
            }
            assertEquals(listOf(2048), library.decodeSizes)
        }

    @Test
    fun backWithNothingPaintedAndNoRecordingLeavesAtOnce() =
        runTest {
            val screen = open()
            screen.send(RequestBack())
            assertFalse(screen.state.exitDialog)
            assertEquals(listOf<MochiEffect>(MochiEffect.ExitToPalette), screen.effects)
        }

    @Test
    fun backWithAPaintedAreaAsksFirst() =
        runTest {
            val screen = open()
            screen.paint(0.5f, 0.5f)
            screen.send(RequestBack())
            assertTrue(screen.state.exitDialog)
            assertTrue(screen.effects.isEmpty())
            screen.send(RequestBack()) // back again keeps the dialog
            assertTrue(screen.state.exitDialog)
            assertTrue(screen.effects.isEmpty())
        }

    @Test
    fun backWithAnActiveRecordingAsksFirst() =
        runTest {
            val screen = open()
            screen.send(RequestBack(recordingActive = true))
            assertTrue(screen.state.exitDialog)
            assertTrue(screen.effects.isEmpty())
        }

    @Test
    fun keepEditingClosesTheDialogOnly() =
        runTest {
            val screen = open()
            screen.paint(0.5f, 0.5f)
            screen.send(RequestBack(), KeepEditing)
            assertFalse(screen.state.exitDialog)
            assertTrue(screen.state.hasRawMask)
            assertTrue(screen.effects.isEmpty())
        }

    @Test
    fun leaveClosesTheDialogAndExits() =
        runTest {
            val screen = open()
            screen.send(RequestBack(recordingActive = true), ConfirmExit)
            assertFalse(screen.state.exitDialog)
            assertEquals(listOf<MochiEffect>(MochiEffect.ExitToPalette), screen.effects)
        }

    @Test
    fun theExitDialogStopsAnOpenStroke() =
        runTest {
            val screen = open()
            screen.send(MaskStrokeStart(0.5f, 0.5f), RequestBack(recordingActive = true), MaskStrokeEnd)
            assertTrue(screen.state.exitDialog)
            assertFalse(screen.state.hasRawMask)
        }

    @Test
    fun theDisabledPullTabExplainsWhyAndKeepsPaint() =
        runTest {
            val screen = open()
            screen.send(SelectToolMode(Deform))
            assertEquals(listOf(MochiNotice.PaintAreaFirst), screen.notices) // AC-02
            assertEquals(Mask, screen.state.toolMode)
            screen.send(DeformDragStart(0.5f, 0.5f))
            assertEquals(-1, screen.sim.physics.dragIndex)

            screen.paint(0.5f, 0.5f)
            assertTrue(screen.state.canEnterDeform) // AC-03
            screen.send(SelectToolMode(Deform))
            assertEquals(Deform, screen.state.toolMode)
            assertEquals(1, screen.notices.size)
        }

    /** P6-B N4: `PaintAreaFirst` turns false once an area grabs, by the brush, a face result or paint center. */
    @Test
    fun thePaintFirstNoticeIsOutdatedOnceAnAreaGrabs() =
        runTest {
            for (paint in listOf<suspend (Screen) -> Unit>(
                { it.paint(0.5f, 0.5f) },
                {
                    it.send(RunAutoFaceMask)
                    runCurrent()
                },
                { it.send(AccessibilityPaintCenterMask) },
            )) {
                val screen = open(detector = { listOf(FaceBounds(0.3f, 0.3f, 0.7f, 0.7f)) })
                screen.send(SelectToolMode(Deform))
                val shown = screen.notices.single()
                assertEquals(MochiNotice.PaintAreaFirst, shown)
                assertFalse(shown.outdatedBy(screen.state))
                paint(screen)
                assertTrue(shown.outdatedBy(screen.state))
                MochiNotice.entries.filter { it != MochiNotice.PaintAreaFirst }.forEach { assertFalse(it.outdatedBy(screen.state)) }
            }
        }

    @Test
    fun aPhotoThatCannotLoadTakesNoInputButBack() =
        runTest {
            val screen = open(FakeLibrary(image = null))
            assertTrue(screen.state.imageLoadFailed)
            assertEquals(listOf(MochiNotice.ImageLoadFailed), screen.notices) // AC-12
            val before = screen.state
            screen.send(
                SelectToolMode(Deform),
                MaskStrokeStart(0.5f, 0.5f),
                MaskStrokeEnd,
                RunAutoFaceMask,
                AccessibilityPaintCenterMask,
                AccessibilityTriggerElasticPull,
                SelectMaskTool(MaskBrushTool.Eraser),
            )
            assertEquals(before, screen.state)
            assertEquals(1, screen.notices.size) // the tab takes no input and says nothing
            screen.send(RequestBack())
            assertEquals(MochiEffect.ExitToPalette, screen.effects.last())
        }

    @Test
    fun aFullyTransparentPhotoAnnouncesItAndAllowsNoPull() =
        runTest {
            var calls = 0
            val screen = open(FakeLibrary(FakeImage(400, 300) { _, _ -> 0 }), detector = { emptyList<FaceBounds>().also { calls++ } })
            assertEquals(listOf(MochiNotice.FullyTransparentImage), screen.notices)
            assertTrue(screen.state.isFullyTransparent)
            assertFalse(screen.state.canAccessibilityPaintCenter)
            screen.send(SelectToolMode(Deform))
            assertEquals(listOf(MochiNotice.FullyTransparentImage, MochiNotice.FullyTransparentImage), screen.notices)
            screen.send(RunAutoFaceMask, AccessibilityPaintCenterMask)
            runCurrent()
            assertEquals(0, calls)
            screen.paint(0.5f, 0.5f)
            assertTrue(screen.state.hasRawMask)
            assertFalse(screen.state.hasGrabbableMask)
            assertTrue(screen.state.canClearMask)
        }

    @Test
    fun transparentPixelsNeitherEnablePullNorGrab() =
        runTest {
            // The left half is transparent.
            val screen = open(FakeLibrary(FakeImage(400, 300) { x, _ -> if (x < 200) 0 else 255 }))
            assertTrue(screen.state.hasTransparency)
            assertTrue(screen.notices.isEmpty())
            screen.paint(0.2f, 0.5f)
            assertTrue(screen.state.hasRawMask)
            assertFalse(screen.state.hasGrabbableMask) // AC-03
            screen.paint(0.75f, 0.5f)
            assertTrue(screen.state.hasGrabbableMask)
            screen.send(SelectToolMode(Deform), DeformDragStart(0.2f, 0.5f))
            assertEquals(-1, screen.sim.physics.dragIndex) // AC-04
            screen.send(DeformDragStart(0.75f, 0.5f))
            assertEquals(0, screen.sim.physics.dragIndex)
        }

    @Test
    fun undoKeepsTwentyMaskStepsAndRecordsNothingElse() =
        runTest {
            val screen = open()
            screen.paint(0.5f, 0.5f)
            // Tools, size, modes and pulls are no Undo steps (AC-09).
            screen.send(SelectMaskTool(MaskBrushTool.Eraser), ChangeBrushSize(0.1f), SelectMaskTool(MaskBrushTool.Brush))
            screen.send(SelectToolMode(Deform))
            screen.drag(0.5f, 0.5f)
            screen.send(SelectToolMode(Mask), UndoMask)
            assertFalse(screen.state.hasRawMask)
            assertFalse(screen.state.canEnterDeform)
            assertFalse(screen.state.canUndoMask)
            assertTrue(screen.state.canRedoMask)
            screen.send(RedoMask)
            assertTrue(screen.state.canEnterDeform)

            repeat(25) { screen.paint(0.04f * it, 0.1f) }
            var undos = 0
            while (screen.state.canUndoMask && undos < 40) {
                screen.send(UndoMask)
                undos++
            }
            assertEquals(20, undos)
            assertTrue(screen.state.hasRawMask) // the oldest steps fell off
            screen.paint(0.9f, 0.9f)
            assertFalse(screen.state.canRedoMask) // a new step empties Redo
            // An eraser stroke that changes nothing is no step.
            screen.send(SelectMaskTool(MaskBrushTool.Eraser))
            val steps = countUndos(screen)
            screen.paint(0.4f, 0.9f)
            assertEquals(steps, countUndos(screen))
        }

    /** Undoes every step, counts them, then redoes them all. */
    private fun countUndos(screen: Screen): Int {
        var n = 0
        while (screen.state.canUndoMask && n < 40) {
            screen.send(UndoMask)
            n++
        }
        repeat(n) { screen.send(RedoMask) }
        return n
    }

    @Test
    fun clearEmptiesTheMaskInOneStep() =
        runTest {
            val screen = open()
            screen.paint(0.5f, 0.5f)
            screen.send(ClearMaskAll)
            assertFalse(screen.state.hasRawMask)
            assertFalse(screen.state.canClearMask)
            screen.send(UndoMask)
            assertTrue(screen.state.hasGrabbableMask)
        }

    @Test
    fun framesMoveTheMeshWithoutReemittingTheStateAndRestIsTheOriginal() =
        runTest {
            val screen = open()
            screen.paint(0.5f, 0.5f)
            screen.send(SelectToolMode(Deform))
            val sim = screen.sim
            val emissions = mutableListOf<MochiUiState>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { screen.viewModel.state.toList(emissions) }
            assertFalse(sim.runsFrameLoop)

            screen.send(DeformDragStart(0.5f, 0.5f), DeformDragMove(0.6f, 0.5f))
            assertTrue(sim.runsFrameLoop)
            screen.frame()
            assertTrue(sim.maxShift() > 0f) // AC-04: the first frame moves the mesh
            repeat(6) { screen.frame() }
            screen.send(DeformDragEnd())
            screen.settle()
            assertFalse(sim.isPhysicsActive) // AC-05: at rest, 0fps
            assertEquals(1, emissions.size, "frames and the drag re-emit nothing")
            assertTrue(screen.notices.isEmpty(), "a finger release says nothing")
            assertEquals(0, sim.physics.count, "at rest no layer: the original alone")
            assertEquals(0f, sim.maxShift())
        }

    @Test
    fun aSecondFingerCancelsTheStrokeAndReleasesTheDrag() =
        runTest {
            val screen = open()
            screen.send(MaskStrokeStart(0.5f, 0.5f), MaskStrokeMove(0.6f, 0.5f))
            assertTrue(screen.sim.mask.nonZeroPixels > 0)
            screen.send(MaskStrokeCancel) // AC-08
            assertEquals(0, screen.sim.mask.nonZeroPixels)
            assertFalse(screen.state.canUndoMask)

            screen.paint(0.5f, 0.5f)
            screen.send(SelectToolMode(Deform), DeformDragStart(0.5f, 0.5f), DeformDragMove(0.6f, 0.5f))
            repeat(3) { screen.frame() }
            screen.send(DeformDragCancel)
            assertEquals(-1, screen.sim.physics.dragIndex)
            assertEquals(1, screen.sim.physics.count, "the rebound runs like a release")
            assertTrue(screen.sim.isPhysicsActive)
        }

    @Test
    fun reduceMotionReturnsInTheReleaseFrame() =
        runTest {
            val screen = open()
            screen.paint(0.5f, 0.5f)
            screen.send(UpdateReduceMotion(true), SelectToolMode(Deform), DeformDragStart(0.5f, 0.5f), DeformDragMove(0.6f, 0.5f))
            repeat(3) { screen.frame() }
            assertTrue(screen.sim.maxShift() > 0f)
            screen.send(DeformDragEnd())
            assertFalse(screen.sim.isPhysicsActive) // AC-15
            assertEquals(0, screen.sim.physics.count)
        }

    /** AC-20: the stretched layer grabs its own region where it shows; another region grabs on its own during the rebound. */
    @Test
    fun theShownLayerGrabsItsRegionAndAnotherRegionGrabsDuringTheRebound() =
        runTest {
            val screen = open()
            screen.paint(0.25f, 0.5f)
            screen.paint(0.75f, 0.5f)
            val sim = screen.sim
            screen.send(SelectToolMode(Deform), DeformDragStart(0.25f, 0.5f), DeformDragMove(0.35f, 0.5f))
            repeat(20) { screen.frame() }
            screen.send(DeformDragEnd())
            screen.frame()
            val left = sim.physics.region[0]
            assertFalse(sim.mask.grabbable(0.34f, 0.5f), "unpainted on the original")
            screen.send(DeformDragStart(0.34f, 0.5f))
            assertEquals(1, sim.physics.count, "the layer there holds the same spring")
            assertEquals(left, sim.physics.region[sim.physics.dragIndex])
            screen.send(DeformDragEnd(), DeformDragStart(0.75f, 0.5f), DeformDragMove(0.8f, 0.5f))
            assertEquals(2, sim.physics.count)
            assertTrue(sim.physics.region[sim.physics.dragIndex] != left)
        }

    /**
     * Spec 8절: each finger holds its own painted region and lets go on its own; a second finger on a held region or off
     * the paint claims nothing, so a stream with no grab stays a pinch. Cancel and a mode change let go of every finger.
     */
    @Test
    fun eachFingerHoldsItsOwnRegionAndReleasesOnlyItself() =
        runTest {
            val screen = open()
            screen.paint(0.25f, 0.5f)
            screen.paint(0.75f, 0.5f)
            val physics = screen.sim.physics
            screen.send(SelectToolMode(Deform), DeformDragStart(0.05f, 0.05f, pointer = 7L))
            assertFalse(physics.isDragging, "off the paint: the stream stays unclaimed for the pinch")
            screen.send(DeformDragStart(0.25f, 0.5f, pointer = 1L), DeformDragStart(0.26f, 0.5f, pointer = 2L))
            assertFalse(physics.holds(2L), "the held region refuses a second finger")
            screen.send(DeformDragStart(0.75f, 0.5f, pointer = 2L))
            assertTrue(physics.holds(1L) && physics.holds(2L))
            assertEquals(2, physics.count)
            val right = physics.region[physics.dragIndex]
            screen.send(DeformDragMove(0.35f, 0.5f, pointer = 1L), DeformDragMove(0.75f, 0.6f, pointer = 2L))
            repeat(6) { screen.frame() }
            screen.send(DeformDragEnd(pointer = 1L))
            assertFalse(physics.holds(1L))
            assertTrue(physics.holds(2L), "only the matching finger lets go")
            repeat(60) { screen.frame() }
            assertEquals(1, physics.count)
            assertEquals(right, physics.region[physics.dragIndex])
            screen.send(DeformDragStart(0.25f, 0.5f, pointer = 3L), DeformDragCancel)
            assertFalse(physics.isDragging, "a cancelled stream lets go of every finger")
            assertEquals(2, physics.count, "both rebound")
            screen.send(DeformDragStart(0.25f, 0.5f, pointer = 4L), SelectToolMode(Mask))
            assertFalse(physics.isActive, "Mask mode drops every spring at once")
        }

    /** AC-24: a pull starts only on the shown photo, never on a layer stretched past its edge; a started pull may leave it. */
    @Test
    fun aPullStartsOnlyOnTheShownPhoto() =
        runTest {
            val screen = open()
            screen.paint(0.95f, 0.5f)
            val sim = screen.sim
            screen.send(SelectToolMode(Deform), DeformDragStart(0.95f, 0.5f), DeformDragMove(1.3f, 0.5f))
            assertEquals(0, sim.physics.dragIndex, "the started pull follows the finger past the edge")
            repeat(20) { screen.frame() }
            assertTrue(sim.maxShift() > 0f)
            screen.send(DeformDragEnd())
            screen.frame()
            for ((u, v) in listOf(1.02f to 0.5f, -0.01f to 0.5f, Float.NaN to 0.5f, 0.5f to Float.POSITIVE_INFINITY)) {
                screen.send(DeformDragStart(u, v))
                assertEquals(-1, sim.physics.dragIndex, "start ($u, $v)")
            }
            screen.send(DeformDragStart(0.95f, 0.5f))
            assertTrue(sim.physics.dragIndex >= 0, "the photo inside still grabs")
        }

    /** Spec 얼굴 검출 입력 검증: only mask edits wait; tabs, tools, size and pulls of the existing area go on. */
    @Test
    fun faceDetectionBlocksOnlyMaskEdits() =
        runTest {
            val faces = CompletableDeferred<List<FaceBounds>>()
            var calls = 0
            val screen = open(detector = { faces.await().also { calls++ } })
            val sim = screen.sim
            screen.paint(0.25f, 0.5f)
            screen.paint(0.25f, 0.9f)
            val painted = sim.mask.copyPixels()
            screen.send(RunAutoFaceMask)
            runCurrent()
            with(screen.state) {
                assertTrue(autoMaskLoading)
                assertFalse(canUndoMask)
                assertFalse(canClearMask)
                assertFalse(canAccessibilityPaintCenter)
            }
            screen.send(
                MaskStrokeStart(0.7f, 0.5f),
                MaskStrokeMove(0.8f, 0.5f),
                MaskStrokeEnd,
                ClearMaskAll,
                UndoMask,
                RedoMask,
                AccessibilityPaintCenterMask,
                RunAutoFaceMask,
            )
            assertContentEquals(painted, sim.mask.pixels)
            screen.send(SelectMaskTool(MaskBrushTool.Eraser), ChangeBrushSize(0.15f))
            assertEquals(MaskBrushTool.Eraser, screen.state.maskTool)
            assertEquals(0.15f, screen.state.brushRadiusRatio)

            // The existing area pulls during detection.
            screen.send(SelectToolMode(Deform))
            assertEquals(Deform, screen.state.toolMode)
            screen.drag(0.25f, 0.5f)
            screen.send(AccessibilityTriggerElasticPull)
            assertEquals(1, sim.physics.count, "the pull restarts the region's own spring")
            assertContentEquals(painted, sim.mask.pixels)
            screen.send(SelectToolMode(Mask))
            assertTrue(screen.state.autoMaskLoading, "detection goes on in Paint")

            // A result during a drag, with another region rebounding: added once; the mode, the drag and the rebound kept.
            screen.send(SelectToolMode(Deform), DeformDragStart(0.25f, 0.9f), DeformDragMove(0.3f, 0.9f))
            repeat(6) { screen.frame() }
            screen.send(DeformDragEnd(), DeformDragStart(0.25f, 0.5f), DeformDragMove(0.3f, 0.5f))
            repeat(6) { screen.frame() }
            val physics = sim.physics
            assertEquals(2, physics.count)
            val springs = {
                List(physics.count) { listOf(physics.originU[it], physics.curX[it], physics.curY[it], physics.velX[it], physics.velY[it]) }
            }
            val before = springs()
            val dragged = physics.dragIndex
            faces.complete(listOf(FaceBounds(0.6f, 0.3f, 0.9f, 0.7f)))
            runCurrent()
            assertEquals(1, calls)
            with(screen.state) {
                assertFalse(autoMaskLoading)
                assertEquals(Deform, toolMode)
                assertTrue(canUndoMask)
            }
            assertEquals(dragged, physics.dragIndex)
            assertEquals(before, springs(), "origin, cur and vel of the drag and the rebound stay")
            screen.send(DeformDragEnd())
            screen.send(DeformDragStart(0.75f, 0.5f)) // the new area grabs after the refresh
            assertTrue(sim.physics.dragIndex >= 0)
            screen.send(DeformDragEnd(), SelectToolMode(Mask), UndoMask)
            assertContentEquals(painted, sim.mask.pixels, "one Undo step for the result")
        }

    /** Spec 얼굴 검출 입력 검증: a result during the rebound keeps the springs; the face apart is its own resting region. */
    @Test
    fun aFaceResultDuringTheReboundKeepsTheSpringsAndAddsOneStep() =
        runTest {
            val faces = CompletableDeferred<List<FaceBounds>>()
            val screen = open(detector = { faces.await() })
            val sim = screen.sim
            screen.paint(0.25f, 0.5f)
            val painted = sim.mask.copyPixels()
            screen.send(RunAutoFaceMask)
            runCurrent()
            screen.send(SelectToolMode(Deform), DeformDragStart(0.25f, 0.5f), DeformDragMove(0.32f, 0.5f))
            repeat(6) { screen.frame() }
            screen.send(DeformDragEnd())
            repeat(2) { screen.frame() }
            val physics = sim.physics
            val spring = listOf(physics.count, physics.curX[0], physics.curY[0], physics.velX[0], physics.velY[0])
            assertTrue(sim.maxShift() > 0f, "rebounding")
            // AC-20: the face apart from the paint is its own region and stays at rest; the springs stay.
            faces.complete(listOf(FaceBounds(0.6f, 0.3f, 0.9f, 0.7f)))
            runCurrent()
            assertEquals(spring, listOf(physics.count, physics.curX[0], physics.curY[0], physics.velX[0], physics.velY[0]))
            val face = sim.regions.at(0.75f, 0.5f)
            assertTrue(face >= 0 && face != physics.region[0], "the face is a region of its own")
            assertEquals(null, sim.deformer.meshOf(face), "the face shows the original")
            assertEquals(Deform, screen.state.toolMode)
            screen.settle()
            assertEquals(0f, sim.maxShift())
            screen.send(SelectToolMode(Mask))
            assertEquals(2, countUndos(screen), "the paint and one step for the result")
            screen.send(UndoMask)
            assertContentEquals(painted, sim.mask.pixels)
        }

    @Test
    fun anEmptyMaskDuringDetectionStillExplainsTheTab() =
        runTest {
            val screen = open(detector = { awaitCancellation() })
            screen.send(RunAutoFaceMask)
            runCurrent()
            screen.send(SelectToolMode(Deform))
            assertEquals(listOf(MochiNotice.PaintAreaFirst), screen.notices)
        }

    @Test
    fun anAlreadyPaintedFaceAddsNoStep() =
        runTest {
            val face = listOf(FaceBounds(0.3f, 0.3f, 0.7f, 0.7f))
            val screen = open(detector = { face })
            screen.send(RunAutoFaceMask)
            runCurrent()
            assertTrue(screen.state.hasGrabbableMask)
            screen.send(RunAutoFaceMask)
            runCurrent()
            assertEquals(1, countUndos(screen))
        }

    @Test
    fun noFaceAFailureAndTenSecondsKeepTheMask() =
        runTest {
            var detect: suspend () -> List<FaceBounds> = { emptyList() }
            val screen = open(detector = { detect() })
            screen.paint(0.2f, 0.2f)
            val painted = screen.sim.mask.nonZeroPixels

            screen.send(RunAutoFaceMask)
            runCurrent()
            assertEquals(MochiNotice.AutoFaceNoFace, screen.notices.last()) // AC-10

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
            assertEquals(listOf(MochiNotice.AutoFaceNoFace, MochiNotice.AutoFaceFailed, MochiNotice.AutoFaceFailed), screen.notices)
            assertEquals(Mask, screen.state.toolMode)
            assertEquals(painted, screen.sim.mask.nonZeroPixels)
            assertTrue(screen.state.canUndoMask)
        }

    @Test
    fun theBackgroundDropsSpringsAndHoldsTheFaceResultForTheForeground() =
        runTest {
            val faces = CompletableDeferred<List<FaceBounds>>()
            val screen = open(detector = { faces.await() })
            val sim = screen.sim
            screen.paint(0.25f, 0.5f)
            screen.send(SelectToolMode(Deform))
            screen.drag(0.25f, 0.5f)
            screen.send(OnBackground) // AC-13
            assertEquals(0, sim.physics.count)
            assertFalse(sim.runsFrameLoop)
            assertEquals(0f, sim.maxShift())
            screen.send(OnForeground, SelectToolMode(Mask), MaskStrokeStart(0.8f, 0.8f), MaskStrokeMove(0.9f, 0.8f), OnBackground)
            assertEquals(1, countUndos(screen), "the unfinished stroke went back")
            screen.send(OnForeground, RunAutoFaceMask)
            runCurrent()
            screen.send(OnBackground)
            faces.complete(listOf(FaceBounds(0.6f, 0.3f, 0.9f, 0.7f)))
            runCurrent()
            assertTrue(screen.state.autoMaskLoading, "held in the background")
            screen.send(OnForeground)
            assertFalse(screen.state.autoMaskLoading)
            screen.send(OnBackground, OnForeground)
            assertEquals(2, countUndos(screen), "applied once")
        }

    @Test
    fun leavingTheScreenDropsTheDetection() =
        runTest {
            val faces = CompletableDeferred<List<FaceBounds>>()
            val screen = open(detector = { faces.await() })
            screen.send(RunAutoFaceMask)
            runCurrent()
            ViewModelStore().apply { put("mochi", screen.viewModel) }.clear()
            faces.complete(listOf(FaceBounds(0.3f, 0.3f, 0.7f, 0.7f)))
            runCurrent()
            assertEquals(0, screen.sim.mask.nonZeroPixels)
            assertTrue(screen.notices.isEmpty())
        }

    @Test
    fun paintCenterStampsTheCenterOrTheNearestOpaquePixel() =
        runTest {
            val screen = open()
            assertTrue(screen.state.canAccessibilityPaintCenter)
            screen.send(AccessibilityPaintCenterMask) // AC-14
            assertTrue(screen.state.hasGrabbableMask)
            assertTrue(screen.state.canUndoMask)
            assertTrue(screen.sim.mask.weightAt(0.5f, 0.5f) > 0.5f)

            val right = open(FakeLibrary(FakeImage(400, 300) { x, _ -> if (x < 300) 0 else 255 }))
            right.send(AccessibilityPaintCenterMask)
            assertTrue(right.state.hasGrabbableMask)
            assertTrue(right.sim.mask.weightAt(0.76f, 0.5f) > 0.5f)
            assertEquals(0f, right.sim.mask.weightAt(0.3f, 0.5f))
        }

    @Test
    fun theElasticPullAnnouncesOnceAtRest() =
        runTest {
            val screen = open()
            screen.paint(0.5f, 0.5f)
            screen.send(AccessibilityTriggerElasticPull)
            assertEquals(0, screen.sim.physics.count, "Paint mode has no pull")
            screen.send(SelectToolMode(Deform))
            assertTrue(screen.state.canAccessibilityElasticPull)
            screen.send(AccessibilityTriggerElasticPull)
            assertEquals(1, screen.sim.physics.count)
            screen.frame()
            screen.send(AccessibilityTriggerElasticPull) // again before the first notice
            assertTrue(screen.notices.isEmpty())
            screen.settle()
            assertEquals(listOf(MochiNotice.ElasticPullDone), screen.notices)

            // A mode switch drops the waiting notice.
            screen.send(AccessibilityTriggerElasticPull, SelectToolMode(Mask))
            assertEquals(1, screen.notices.size)

            // Reduce Motion at rest: no spring, the notice at once.
            screen.send(SelectToolMode(Deform), UpdateReduceMotion(true), AccessibilityTriggerElasticPull)
            assertEquals(0, screen.sim.physics.count)
            assertEquals(MochiNotice.ElasticPullDoneReduced, screen.notices.last())
            // Reduce Motion with a drag: the notice waits for the original mesh.
            screen.send(DeformDragStart(0.5f, 0.5f), DeformDragMove(0.6f, 0.5f), AccessibilityTriggerElasticPull)
            assertEquals(2, screen.notices.size)
            screen.send(DeformDragEnd())
            assertEquals(
                listOf(MochiNotice.ElasticPullDone, MochiNotice.ElasticPullDoneReduced, MochiNotice.ElasticPullDoneReduced),
                screen.notices,
            )
        }

    @Test
    fun theElasticPullTakesTheKeptPointNearestATransparentCenter() =
        runTest {
            val screen = open(FakeLibrary(FakeImage(400, 300) { x, _ -> if (x < 220) 0 else 255 }))
            screen.paint(0.8f, 0.5f)
            screen.send(SelectToolMode(Deform), AccessibilityTriggerElasticPull)
            val physics = screen.sim.physics
            assertEquals(1, physics.count)
            assertTrue(screen.sim.mask.grabbable(physics.originU[0], physics.originV[0]))
            assertTrue(physics.originU[0] >= 0.55f)
        }

    @Test
    fun nonFiniteInputLeavesTheEditAsItWas() =
        runTest {
            val screen = open()
            val before = screen.state
            screen.send(
                MaskStrokeStart(Float.NaN, 0.5f),
                MaskStrokeEnd,
                ChangeBrushSize(Float.NaN),
                ChangeBrushSize(Float.POSITIVE_INFINITY),
            )
            assertEquals(before, screen.state) // AC-07
            screen.paint(0.5f, 0.5f)
            screen.send(SelectToolMode(Deform), DeformDragStart(Float.NaN, 0.5f))
            assertEquals(-1, screen.sim.physics.dragIndex)
            screen.send(DeformDragStart(0.5f, 0.5f), DeformDragMove(Float.POSITIVE_INFINITY, Float.NaN))
            repeat(3) { screen.frame() }
            assertTrue(screen.sim.maxShift().isFinite())
        }

    private class Screen(
        val viewModel: MochiEditViewModel,
        val effects: List<MochiEffect>,
    ) {
        private var now = 0L
        val state get() = viewModel.state.value
        val sim get() = checkNotNull(viewModel.simulation)
        val notices get() = effects.filterIsInstance<MochiEffect.ShowNotice>().map { it.notice }

        fun send(vararg intents: MochiIntent) = intents.forEach(viewModel::onIntent)

        fun paint(
            u: Float,
            v: Float,
        ) = send(MaskStrokeStart(u, v), MaskStrokeEnd)

        fun drag(
            u: Float,
            v: Float,
        ) = send(DeformDragStart(u, v), DeformDragMove(u + 0.05f, v), DeformDragEnd())

        fun frame() {
            now += 16_666_667L
            sim.frame(now)
        }

        fun settle() {
            var frames = 0
            while (sim.runsFrameLoop && frames++ < 600) frame()
            assertFalse(sim.isPhysicsActive)
        }
    }

    private suspend fun TestScope.open(
        library: FakeLibrary = FakeLibrary(),
        detector: FaceDetector = FaceDetector { emptyList() },
    ): Screen {
        val viewModel = MochiEditViewModel("1", library, detector)
        val effects = mutableListOf<MochiEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(effects) }
        viewModel.state.first { it.imageLoaded || it.imageLoadFailed }
        return Screen(viewModel, effects)
    }

    /** The largest vertex move over the front layers, uv; 0f at rest. */
    private fun MochiSimulationState.maxShift(): Float {
        var largest = 0f
        for (i in 0 until physics.count) {
            val mesh = deformer.meshOf(physics.region[i]) ?: continue
            for (k in 0 until 2 * mesh.spec.vertexCount) largest = maxOf(largest, abs(mesh.shown[k] - mesh.base[k]))
        }
        return largest
    }

    /** A pixel-less image; [alpha] gives each pixel's alpha, or null for no alpha channel. */
    private class FakeImage(
        override val width: Int,
        override val height: Int,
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
    ) : PhotoLibrary {
        val decodeSizes = mutableListOf<Int>()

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

        override suspend fun decode(
            id: String,
            maxSidePx: Int,
        ): ImageBitmap {
            decodeSizes += maxSidePx
            return image ?: error("unreadable")
        }

        override suspend fun save(image: ImageBitmap): String = error("the mochi screen never saves")
    }
}

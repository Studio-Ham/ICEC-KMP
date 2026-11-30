package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.IntSize
import com.studioham.icec.face.FaceDetector
import com.studioham.icec.feature.editor.SaveError
import com.studioham.icec.media.PhotoLibrary
import com.studioham.icec.media.PhotoPage
import com.studioham.icec.media.SaveException
import com.studioham.icec.media.SaveResolutionCap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.math.max
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The MochiEditViewModel save through the real offscreen renderer and `library.save()` (AC-12, AC-13, AC-15). */
@OptIn(ExperimentalCoroutinesApi::class)
class MochiViewModelSaveTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun aFailedSaveKeepsTheEditAndTheRetrySavesTheDeformedPhoto() =
        runTest {
            val library = FakeLibrary(IntSize(200, 150), failure = SaveException.NoSpace())
            val viewModel = MochiEditViewModel("1", library, NoFaces)
            viewModel.state.first { it.imageLoaded }
            viewModel.onIntent(MochiIntent.UpdateReduceMotion(true))
            viewModel.onIntent(MochiIntent.AccessibilityAddCenterDeform)

            viewModel.onIntent(MochiIntent.ClickSave)
            assertEquals(SaveError.NoSpace, viewModel.state.first { !it.saving }.saveError)
            assertNull(library.saved)
            assertEquals(1, viewModel.state.value.pinnedPointCount) // UX-016: the edit stays

            library.failure = null
            viewModel.onIntent(MochiIntent.ClickSave)
            assertEquals(MochiEffect.Saved("new"), viewModel.effects.first { it is MochiEffect.Saved })
            val saved = assertNotNull(library.saved).toPixelMap()
            val source = gradient(200, 150).toPixelMap()
            assertEquals(200, saved.width) // the original size
            assertEquals(150, saved.height)
            // The outer vertices never move, so the corners are the source pixels exactly (AC-12).
            for ((x, y) in listOf(0 to 0, 199 to 0, 0 to 149, 199 to 149, 5 to 5)) {
                assertEquals(source[x, y], saved[x, y], "corner $x,$y")
            }
            // The center pin moved pixels there.
            val changed = (80 until 120).count { x -> (55 until 95).any { y -> saved[x, y] != source[x, y] } }
            assertTrue(changed > 10, "Only $changed center columns changed")
        }

    @Test
    fun aPhotoOverTheCapSavesAtTheCappedSize() =
        runTest {
            // A 1/4 pixel cap halves both sides: 200 x 150 saves as 100 x 75 (AC-15).
            val library =
                FakeLibrary(IntSize(200, 150), saveResolutionCap = SaveResolutionCap(maxPixels = 200L * 150 / 4, maxLongSidePx = 4096))
            val viewModel = MochiEditViewModel("1", library, NoFaces)
            assertTrue(viewModel.state.first { it.imageLoaded }.willDownscaleOnSave)
            viewModel.onIntent(MochiIntent.AccessibilityAddCenterDeform)

            viewModel.onIntent(MochiIntent.ClickSave)
            assertEquals(MochiEffect.Saved("new"), viewModel.effects.first { it is MochiEffect.Saved })
            val saved = assertNotNull(library.saved)
            assertEquals(100, saved.width)
            assertEquals(75, saved.height)
            assertEquals(gradient(100, 75).toPixelMap()[0, 0], saved.toPixelMap()[0, 0])
        }

    /** A diagonal red-to-blue gradient, so any pixel shift changes a color. */
    private fun gradient(
        width: Int,
        height: Int,
    ): ImageBitmap {
        val image = ImageBitmap(width, height)
        val paint =
            Paint().apply {
                shader = LinearGradientShader(Offset.Zero, Offset(width.toFloat(), height.toFloat()), listOf(Color.Red, Color.Blue))
            }
        Canvas(image).drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        return image
    }

    /** Decodes a gradient of [size] scaled to fit `maxSidePx`, like `PhotoLibrary.decode`. */
    private inner class FakeLibrary(
        private val size: IntSize,
        override val saveResolutionCap: SaveResolutionCap = SaveResolutionCap(),
        var failure: Exception? = null,
    ) : PhotoLibrary {
        var saved: ImageBitmap? = null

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

        override suspend fun dimensions(id: String) = size

        override suspend fun decode(
            id: String,
            maxSidePx: Int,
        ): ImageBitmap {
            val longSide = max(size.width, size.height)
            if (maxSidePx >= longSide) return gradient(size.width, size.height)
            return gradient(size.width * maxSidePx / longSide, size.height * maxSidePx / longSide)
        }

        override suspend fun save(image: ImageBitmap): String {
            failure?.let { throw it }
            saved = image
            return "new"
        }
    }

    private companion object {
        val NoFaces = FaceDetector { emptyList() }
    }
}

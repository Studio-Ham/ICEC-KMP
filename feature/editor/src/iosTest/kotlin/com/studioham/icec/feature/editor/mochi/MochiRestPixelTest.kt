package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

/** Spec 테스트 계획 정지 픽셀 비교 (AC-05): Skia draws the same bytes before a grab and after the rebound settles. */
class MochiRestPixelTest {
    @Test
    fun theSettledPhotoDrawsTheSameBytesAsBeforeTheGrab() {
        // A busy texture, so a shift under a pixel changes the color.
        val image = ImageBitmap(WIDTH, HEIGHT)
        val paint = Paint().apply { blendMode = BlendMode.Src }
        Canvas(image).apply {
            for (y in 0 until HEIGHT) {
                for (x in 0 until WIDTH) {
                    paint.color = Color(x * 37 % 256, y * 53 % 256, x * y % 256)
                    drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, paint)
                }
            }
        }
        val simulation = MochiSimulationState(image, null)
        simulation.mask.restore(ByteArray(simulation.mask.width * simulation.mask.height) { -1 })
        simulation.flushMask()
        val before = render(simulation)

        val origin = simulation.grabPoint(0.5f, 0.5f)!!
        simulation.physics.grab(origin.x, origin.y, 0.5f, 0.5f)
        simulation.physics.drag(0.62f, 0.45f)
        var now = 0L
        repeat(6) { simulation.frame(16_666_667L * ++now) }
        val pulled = render(simulation)
        assertTrue(pulled.indices.count { pulled[it] != before[it] } > 100, "the pull moves pixels")
        simulation.physics.release()
        while (simulation.runsFrameLoop) simulation.frame(16_666_667L * ++now)

        assertContentEquals(before, render(simulation))
    }

    private fun render(simulation: MochiSimulationState): IntArray {
        val target = ImageBitmap(WIDTH, HEIGHT)
        simulation.renderer.draw(Canvas(target))
        return IntArray(WIDTH * HEIGHT).also { target.readPixels(it) }
    }

    private companion object {
        const val WIDTH = 160
        const val HEIGHT = 120
    }
}

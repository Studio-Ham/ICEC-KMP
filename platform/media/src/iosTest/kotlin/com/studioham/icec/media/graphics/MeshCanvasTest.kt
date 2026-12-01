package com.studioham.icec.media.graphics

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.VertexMode
import androidx.compose.ui.graphics.Vertices
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Skia pixel checks for the iOS graphics adapters (docs/specs/mochi-elastic.md 5절). */
class MeshCanvasTest {
    @Test
    fun identityMeshDrawsTheSourceUnchanged() {
        val source = image(4, 4) { x, y -> Color(x * 60, y * 60, 128) }
        val texels = texels(source, cols = 2, rows = 2)

        val drawn = drawMesh(source, cols = 2, rows = 2, positions = texels, width = 4, height = 4)

        assertChannels(source.argb(), drawn, tolerance = 0)
    }

    @Test
    fun meshSamplesLinearlyBetweenTexels() {
        val source = image(2, 1) { x, _ -> if (x == 0) Color.Black else Color.White }
        // Stretch the 2px image to 8px: nearest sampling would give only black and white.
        val positions = texels(source, cols = 1, rows = 1).also { for (i in it.indices step 2) it[i] *= 4 }

        val reds = drawMesh(source, cols = 1, rows = 1, positions = positions, width = 8, height = 1).map { it shr 16 and 0xFF }

        assertTrue(reds[3] in 40..215 && reds[4] in 40..215, "Mid pixels must blend: $reds")
        assertTrue(reds.zipWithNext().all { (a, b) -> a <= b }, "Gradient must rise: $reds")
    }

    @Test
    fun translucentOverlayIsPremultiplied() {
        val color = Color(0xFFE6FA00).copy(alpha = 0.45f)
        val mask = byteArrayOf(255.toByte(), 128.toByte(), 0)
        val surface = MaskOverlaySurface(3, 1)

        surface.update(mask, color, 0, 0, 3, 1)

        // Over black, src-over leaves the premultiplied color; unpremultiplied bytes would show full #E6FA00.
        val expected =
            IntArray(3) { i ->
                val alpha = 0.45f * (mask[i].toInt() and 0xFF) / 255f
                argb((0xE6 * alpha).roundToInt(), (0xFA * alpha).roundToInt(), 0)
            }
        assertChannels(expected, overBlack(surface.image), tolerance = 2)
    }

    @Test
    fun updateRewritesOnlyTheDirtyRectOfTheReusedImage() {
        val color = Color(0xFFE6FA00).copy(alpha = 0.45f)
        val mask = ByteArray(16) { 255.toByte() }
        val surface = MaskOverlaySurface(4, 4)
        val image = surface.image
        surface.update(mask, color, 0, 0, 4, 4)
        val painted = overBlack(image)[0]

        mask.fill(0)
        surface.update(mask, color, 1, 1, 3, 3)

        assertSame(image, surface.image)
        val drawn = overBlack(image)
        val expected = IntArray(16) { i -> if (i % 4 in 1..2 && i / 4 in 1..2) argb(0, 0, 0) else painted }
        assertChannels(expected, drawn, tolerance = 0)
    }

    private fun drawMesh(
        source: ImageBitmap,
        cols: Int,
        rows: Int,
        positions: FloatArray,
        width: Int,
        height: Int,
    ): IntArray {
        val result = ImageBitmap(width, height)
        Canvas(result).drawMeshGrid(
            source,
            cols,
            rows,
            positions,
            Paint(),
            verticesProvider = { gridVertices(source, cols, rows, positions) },
            shaderProvider = { createLinearImageShader(source) },
        )
        return result.argb()
    }

    private fun gridVertices(
        image: ImageBitmap,
        cols: Int,
        rows: Int,
        positions: FloatArray,
    ): Vertices {
        val texels = texels(image, cols, rows)
        val count = (cols + 1) * (rows + 1)
        val indices =
            buildList {
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val v00 = r * (cols + 1) + c
                        val v01 = v00 + cols + 1
                        addAll(listOf(v00, v00 + 1, v01, v01, v00 + 1, v01 + 1))
                    }
                }
            }
        return Vertices(
            VertexMode.Triangles,
            List(count) { Offset(positions[it * 2], positions[it * 2 + 1]) },
            List(count) { Offset(texels[it * 2], texels[it * 2 + 1]) },
            List(count) { Color.White },
            indices,
        )
    }

    /** Row-major `(x, y)` texels per vertex, as the `drawMeshGrid` contract defines them. */
    private fun texels(
        image: ImageBitmap,
        cols: Int,
        rows: Int,
    ) = FloatArray((cols + 1) * (rows + 1) * 2) { i ->
        val k = i / 2
        if (i % 2 == 0) (k % (cols + 1)) * image.width / cols.toFloat() else (k / (cols + 1)) * image.height / rows.toFloat()
    }

    private fun image(
        width: Int,
        height: Int,
        color: (x: Int, y: Int) -> Color,
    ): ImageBitmap {
        val image = ImageBitmap(width, height)
        val canvas = Canvas(image)
        for (y in 0 until height) {
            for (x in 0 until width) {
                canvas.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, Paint().apply { this.color = color(x, y) })
            }
        }
        return image
    }

    private fun overBlack(overlay: ImageBitmap): IntArray {
        val result = image(overlay.width, overlay.height) { _, _ -> Color.Black }
        Canvas(result).drawImage(overlay, Offset.Zero, Paint())
        return result.argb()
    }

    private fun ImageBitmap.argb() = IntArray(width * height).also { readPixels(it) }

    private fun argb(
        red: Int,
        green: Int,
        blue: Int,
    ) = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

    private fun assertChannels(
        expected: IntArray,
        actual: IntArray,
        tolerance: Int,
    ) {
        for (i in expected.indices) {
            for (shift in intArrayOf(24, 16, 8, 0)) {
                val e = expected[i] shr shift and 0xFF
                val a = actual[i] shr shift and 0xFF
                assertTrue(
                    abs(e - a) <= tolerance,
                    "Pixel $i channel>>$shift: expected $e, got $a (${expected[i].toUInt().toString(
                        16,
                    )} vs ${actual[i].toUInt().toString(16)})",
                )
            }
        }
    }
}

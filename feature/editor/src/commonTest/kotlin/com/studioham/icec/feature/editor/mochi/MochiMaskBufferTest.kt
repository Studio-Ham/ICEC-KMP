package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.unit.IntSize
import com.studioham.icec.face.FaceBounds
import com.studioham.icec.feature.editor.mochi.MaskBrushTool.Brush
import com.studioham.icec.feature.editor.mochi.MaskBrushTool.Eraser
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MochiMaskBufferTest {
    // 512 x 384 mask; a radius ratio of 0.1 is 38.4px.
    private val mask = MochiMaskBuffer(4000, 3000, mochiMeshSpec(4000, 3000))

    private fun px(
        x: Int,
        y: Int,
    ) = mask.pixels[y * mask.width + x].toInt() and 0xFF

    private fun stamp(
        u: Float,
        v: Float,
        radius: Float,
        tool: MaskBrushTool,
    ): Boolean {
        mask.beginStroke(u, v, radius, tool)
        return mask.endStroke()
    }

    /** Pixels whose center is within [maxR] px of the mask center. */
    private fun forPixelsWithin(
        maxR: Float,
        block: (x: Int, y: Int, r: Float) -> Unit,
    ) {
        for (y in 0 until mask.height) {
            for (x in 0 until mask.width) {
                val r = hypot(x + 0.5f - mask.width / 2f, y + 0.5f - mask.height / 2f)
                if (r < maxR) block(x, y, r)
            }
        }
    }

    private fun assertCounterExact() = assertEquals(mask.pixels.count { it != 0.toByte() }, mask.nonZeroPixels)

    @Test
    fun mapsKeepTheAspectWithALongSideOf512() {
        assertEquals(IntSize(512, 384), mapSize(4000, 3000))
        assertEquals(IntSize(102, 512), mapSize(2000, 10000))
        assertEquals(IntSize(300, 200), mapSize(300, 200))
        assertEquals(512, mask.width)
        assertEquals(384, mask.height)
    }

    @Test
    fun theBrushPaintsASoftCircleAndSwitchesToACustomMask() {
        assertFalse(mask.hasCustomMask)
        assertTrue(stamp(0.5f, 0.5f, 0.1f, Brush))

        assertTrue(mask.hasCustomMask)
        assertEquals(255, px(256, 192))
        assertEquals(255, px(256 + 19, 192)) // 0.5R: the core
        assertTrue(px(256 + 30, 192) in 1..254) // 0.8R: the feather
        assertEquals(0, px(256 + 40, 192)) // past R
        assertCounterExact()
    }

    @Test
    fun theEraserClearsTheCoreInOnePass() {
        stamp(0.5f, 0.5f, 0.2f, Brush)
        assertTrue(stamp(0.5f, 0.5f, 0.1f, Eraser))
        forPixelsWithin(0.6f * 38.4f) { x, y, _ -> assertEquals(0, px(x, y), "core $x, $y") }
        assertTrue(px(256 + 30, 192) in 1..254)
        assertCounterExact()
    }

    @Test
    fun repeatedEraserPassesTakeTheFeatherToZero() {
        stamp(0.5f, 0.5f, 0.2f, Brush) // 255 out to 46px
        stamp(0.5f, 0.5f, 0.1f, Eraser)
        val afterOne = px(256 + 34, 192) // 0.9R: a = 0.16
        assertTrue(afterOne > 0)

        // At least 1 per pass wherever the stamp is 5% or more (r < ~0.95R): 255 passes always reach 0.
        repeat(254) { stamp(0.5f, 0.5f, 0.1f, Eraser) }
        forPixelsWithin(0.94f * 38.4f) { x, y, _ -> assertEquals(0, px(x, y), "feather $x, $y") }
        assertCounterExact()
        assertTrue(mask.hasCustomMask) // The brush ring outside the eraser stays.

        // An eraser whose core covers the brush clears it all: the whole photo deforms again (AC-07).
        assertTrue(stamp(0.5f, 0.5f, 0.5f, Eraser))
        assertEquals(0, mask.nonZeroPixels)
        assertFalse(mask.hasCustomMask)
        assertCounterExact()
        assertFalse(stamp(0.5f, 0.5f, 0.5f, Eraser), "nothing left to erase")
    }

    @Test
    fun strokesStampEveryThirdOfTheRadiusWithoutGaps() {
        // Radius 19.2px, spacing 6.4px, core 11.5px.
        mask.beginStroke(0.1f, 0.5f, 0.05f, Brush)
        mask.strokeTo(0.9f, 0.5f)
        mask.endStroke()
        for (x in 52..454) assertEquals(255, px(x, 192), "x $x")

        // Moves shorter than the spacing carry over instead of stamping each time or never.
        mask.clear()
        mask.beginStroke(0.1f, 0.25f, 0.05f, Brush)
        for (i in 1..100) mask.strokeTo(0.1f + i / 512f, 0.25f)
        mask.endStroke()
        for (x in 52..145) assertEquals(255, px(x, 96), "x $x")
        assertCounterExact()
    }

    @Test
    fun cancelPutsBackTheMaskFromBeforeTheStroke() {
        stamp(0.3f, 0.5f, 0.1f, Brush)
        val before = mask.copyPixels()
        val count = mask.nonZeroPixels

        mask.beginStroke(0.3f, 0.5f, 0.15f, Eraser)
        mask.strokeTo(0.7f, 0.5f)
        mask.cancelStroke()

        assertContentEquals(before, mask.pixels)
        assertEquals(count, mask.nonZeroPixels)
        mask.strokeTo(0.9f, 0.9f) // Ignored after the cancel.
        assertContentEquals(before, mask.pixels)
    }

    @Test
    fun faceBoxesGetASoftInscribedEllipse() {
        stamp(0.05f, 0.05f, 0.03f, Brush)
        val painted = px(25, 19)
        assertEquals(255, painted)

        // Center (256, 192), radii 128 x 96.
        assertTrue(mask.fillFaces(listOf(FaceBounds(0.25f, 0.25f, 0.75f, 0.75f))))

        assertEquals(255, px(256, 192))
        assertEquals(255, px(256 + 80, 192)) // 0.63 of the radius: the core
        assertTrue(px(256 + 115, 192) in 1..254) // 0.9: the feather
        assertEquals(0, px(130, 98)) // in the box, outside the ellipse
        assertEquals(0, px(450, 300)) // outside the box
        assertEquals(painted, px(25, 19), "painted pixels stay")
        assertFalse(mask.fillFaces(listOf(FaceBounds(0.25f, 0.25f, 0.75f, 0.75f))), "no change the second time")
        assertCounterExact()
    }

    @Test
    fun flushBlursOnlyTheChangesYetMatchesAFullBoxBlur() {
        assertFalse(mask.flush())
        stamp(0.2f, 0.3f, 0.08f, Brush)
        assertTrue(mask.flush())
        assertTrue(mask.changedLeft > 0 && mask.changedRight < mask.width, "only around the stamp")
        assertFalse(mask.flush())
        mask.beginStroke(0.1f, 0.9f, 0.05f, Brush)
        mask.strokeTo(0.99f, 0.99f)
        mask.endStroke()
        assertTrue(mask.flush())
        stamp(0.2f, 0.32f, 0.04f, Eraser)
        mask.fillFaces(listOf(FaceBounds(0.6f, 0.1f, 0.9f, 0.5f)))
        assertTrue(mask.flush())

        // A 9 x 9 box (radius max(2, round(512 * 0.008)) = 4) with clamped edges, computed in full.
        val r = 4
        val area = (2 * r + 1) * (2 * r + 1)
        var mismatches = 0
        var painted = 0
        for (y in 0 until mask.height) {
            for (x in 0 until mask.width) {
                var sum = 0
                for (dy in -r..r) for (dx in -r..r) sum += px((x + dx).coerceIn(0, mask.width - 1), (y + dy).coerceIn(0, mask.height - 1))
                val expected = ((sum + area / 2) / area) / 255f
                if (expected > 0f) painted++
                if (abs(expected - mask.weightAt((x + 0.5f) / mask.width, (y + 0.5f) / mask.height)) > 1e-3f) mismatches++
            }
        }
        assertEquals(0, mismatches)
        assertTrue(painted > 1000)

        val mesh = mochiMeshSpec(4000, 3000)
        for (k in 0 until mesh.vertexCount) {
            val expected = mask.weightAt((k % (mesh.cols + 1)).toFloat() / mesh.cols, (k / (mesh.cols + 1)).toFloat() / mesh.rows)
            assertEquals(expected, mask.vertexWeights[k], "vertex $k")
        }
        assertCounterExact()
    }

    @Test
    fun restoreAndClearKeepTheCounterExact() {
        stamp(0.4f, 0.4f, 0.1f, Brush)
        val copy = mask.copyPixels()
        val count = mask.nonZeroPixels

        mask.clear()
        assertFalse(mask.hasCustomMask)
        mask.restore(copy)
        assertContentEquals(copy, mask.pixels)
        assertEquals(count, mask.nonZeroPixels)
        assertTrue(mask.flush())
        assertEquals(1f, mask.weightAt(0.4f, 0.4f), 1e-5f)
    }

    private fun scan(
        width: Int,
        height: Int,
        alpha: (x: Int, y: Int) -> Int,
    ) = scanAlpha(width, height) { y, row -> for (x in row.indices) row[x] = (alpha(x, y) shl 24) or 0xFFFFFF }

    @Test
    fun alphaScanFlagsTransparencyAndMapsTheAlpha() {
        val opaque = scan(300, 200) { _, _ -> 255 }
        assertFalse(opaque.hasTransparency)
        assertFalse(opaque.isFullyTransparent)
        assertEquals(1f, opaque.alphaAt(0.5f, 0.5f), 1e-5f)

        val onePixel = scan(300, 200) { x, y -> if (x == 7 && y == 9) 0 else 255 }
        assertTrue(onePixel.hasTransparency)
        assertFalse(onePixel.isFullyTransparent)

        assertTrue(scan(300, 200) { _, _ -> 12 }.isFullyTransparent)
        assertFalse(scan(300, 200) { x, y -> if (x == 299 && y == 199) 13 else 0 }.isFullyTransparent)

        val half = scan(1024, 512) { x, _ -> if (x < 512) 0 else 255 }
        assertEquals(512, half.width)
        assertEquals(256, half.height)
        for (y in 0 until half.height) {
            for (x in 0 until half.width) {
                assertEquals(if (x < 256) 0 else 255, half.alpha[y * half.width + x].toInt() and 0xFF, "$x, $y")
            }
        }
        assertTrue(half.alphaAt(0.25f, 0.5f) < MIN_WEIGHT)
        assertEquals(1f, half.alphaAt(0.75f, 0.5f), 1e-5f)
    }
}

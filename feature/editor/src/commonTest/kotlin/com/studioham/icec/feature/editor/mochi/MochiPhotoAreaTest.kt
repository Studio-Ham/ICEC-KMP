package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// AC-22 (Pull mode gives the photo more room, pulls wait for the panel) and AC-24 (a square line on the photo's own edges).
class MochiPhotoAreaTest {
    /** The canvas under a 48dp status row when the controls want [panel] in a one-column body [body] high. */
    private fun canvas(
        body: Dp,
        panel: Dp,
    ) = body - 48.dp - minOf(panel, checkNotNull(mochiControlsCap(body)))

    @Test
    fun pullModeGivesTheCanvasWhatThePaintToolsUse() {
        // 320 x 700 (Figma 717:815, no insets): body 644dp. Paint keeps its 319dp panel; Pull is about 121dp.
        assertEquals(277.dp, canvas(644.dp, 319.dp))
        assertEquals(475.dp, canvas(644.dp, 121.dp))
        // 320 x 568 with a 20dp status bar: body 492dp. Paint scrolls its tools above the 150dp canvas minimum.
        assertEquals(150.dp, canvas(492.dp, 319.dp))
        assertEquals(323.dp, canvas(492.dp, 121.dp))
    }

    @Test
    fun pullOpensOnlyWhenThePanelHasSettledInPullMode() {
        assertTrue(mochiPullReady(MochiToolMode.Deform, MochiToolMode.Deform, running = false))
        // Pull, Paint, Pull within the resize: back on Pull but still moving, so the canvas may still resize.
        assertFalse(mochiPullReady(MochiToolMode.Deform, MochiToolMode.Deform, running = true))
        assertFalse(mochiPullReady(MochiToolMode.Mask, MochiToolMode.Deform, running = true))
        assertFalse(mochiPullReady(MochiToolMode.Deform, MochiToolMode.Mask, running = true))
        assertFalse(mochiPullReady(MochiToolMode.Mask, MochiToolMode.Mask, running = false))
    }

    @Test
    fun theFrameLineStaysInsideThePhoto() {
        val shown = Rect(16f, 99f, 374f, 547f)
        val line = 3f
        val frame = photoFrameRect(shown, line)
        // The stroke's outer edge is the photo's edge: nothing draws outside the photo.
        assertEquals(shown, Rect(frame.left - line / 2, frame.top - line / 2, frame.right + line / 2, frame.bottom + line / 2))
        assertTrue(shown.contains(frame.topLeft) && shown.contains(frame.center))
    }
}

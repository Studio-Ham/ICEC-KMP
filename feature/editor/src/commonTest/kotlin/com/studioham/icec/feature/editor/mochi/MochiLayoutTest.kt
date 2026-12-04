package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// docs/specs/mochi-elastic.md 9절, 10절 and Wiki ui-ux-spec 짧은 창 기준.
class MochiLayoutTest {
    @Test
    fun thePanelCapLeavesTheStatusRowAndTheCanvasMinimum() {
        assertEquals(402.dp, mochiControlsCap(600.dp))
        assertEquals(319.dp, mochiControlsCap(517.dp))
        assertEquals(306.dp, mochiControlsCap(504.dp)) // Figma 677:150 short window 390 x 560
        assertEquals(145.dp, mochiControlsCap(343.dp))
        assertNull(mochiControlsCap(342.dp)) // the whole body scrolls
    }

    @Test
    fun theCanvasTakesWhatThePanelLeaves() {
        // P = 319dp at 100% text: no scroll from 517dp, a 150dp canvas below it.
        fun canvas(body: Dp) = body - 48.dp - minOf(319.dp, checkNotNull(mochiControlsCap(body)))
        assertEquals(233.dp, canvas(600.dp))
        assertEquals(150.dp, canvas(517.dp))
        assertEquals(150.dp, canvas(504.dp))
    }

    /** AC-18: a screen reader step is ±10% toward a finite, different target; an invalid or idle step changes nothing. */
    @Test
    fun aSliderStepIsTenPercentTowardAValidTarget() {
        val range = 0f..1f
        assertEquals(0.6f, sliderStep(0.5f, 0.7f, range)!!, 1e-6f)
        assertEquals(0.4f, sliderStep(0.5f, 0.2f, range)!!, 1e-6f)
        for (target in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0.5f)) {
            assertNull(sliderStep(0.5f, target, range), "target $target")
        }
        assertNull(sliderStep(1f, 1.5f, range)) // already at 100%
        assertNull(sliderStep(0f, -0.5f, range)) // already at 0%
        assertEquals(1f, sliderStep(0.95f, 1f, range)!!, 1e-6f)
        // The brush size keeps its own range: 10% of 0.03..0.20.
        assertEquals(0.097f, sliderStep(0.08f, 0.2f, 0.03f..0.20f)!!, 1e-6f)
    }
}

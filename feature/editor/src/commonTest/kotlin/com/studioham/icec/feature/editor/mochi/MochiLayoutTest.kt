package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// docs/specs/mochi-elastic.md 10절 and Wiki ui-ux-spec 짧은 창 기준.
class MochiLayoutTest {
    @Test
    fun thePanelCapLeavesTheStatusRowAndTheCanvasMinimum() {
        assertEquals(402.dp, mochiControlsCap(600.dp))
        assertEquals(319.dp, mochiControlsCap(517.dp))
        assertEquals(306.dp, mochiControlsCap(504.dp)) // Figma 684:729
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
}

package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MochiStatusRowCapTest {
    @Test
    fun tallerStatusRowKeepsTheCanvasMinimum() {
        // Large text: an 80dp status row instead of 48dp. The canvas keeps 150dp and the panel at least 145dp.
        assertEquals(170.dp, mochiControlsCap(400.dp, 80.dp))
        assertEquals(145.dp, mochiControlsCap(375.dp, 80.dp))
        assertNull(mochiControlsCap(374.dp, 80.dp)) // the whole body scrolls
        // The default stays the 48dp row.
        assertEquals(mochiControlsCap(400.dp), mochiControlsCap(400.dp, 48.dp))
    }
}

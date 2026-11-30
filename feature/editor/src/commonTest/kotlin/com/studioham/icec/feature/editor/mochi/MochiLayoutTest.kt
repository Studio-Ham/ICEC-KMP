package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The portrait column split (N03) and the Figma gap rule, content heights in dp under the safe area and the top bar. */
class MochiLayoutTest {
    @Test
    fun everyWindowReachesTheFullSaveButtonAndEveryControl() {
        // 390 x 280dp split screen: 224dp. The photo minimum, the full save button and a scroll strip do not all fit,
        // so the whole column scrolls: photo 150dp, then the controls, then the save button.
        assertNull(mochiControlsCap(224.dp))
        // 390 x 480dp: 424dp. Photo 150dp, controls 274dp: the save button 96dp under a 178dp scroll strip.
        assertEquals(274.dp, mochiControlsCap(424.dp))
        // iPhone 17 Pro 402 x 874pt: 722dp under the safe area and the bar. The controls get up to 572dp.
        assertEquals(572.dp, mochiControlsCap(722.dp))
        // Any cap leaves the full save button (96dp with its padding) and a 68dp strip of controls.
        for (height in 0..1200) {
            val cap = mochiControlsCap(height.dp) ?: continue
            assertTrue(cap >= 164.dp && mochiPinsSave(cap), "${height}dp gave $cap")
        }
        // A pane too short to pin the button scrolls it with the controls.
        assertFalse(mochiPinsSave(150.dp))
        assertTrue(mochiPinsSave(164.dp))
    }

    @Test
    fun theFigmaGapGoesByTheContentHeight() {
        // The Figma frame (884dp) under its 56dp top bar.
        assertTrue(mochiRoomy(828.dp))
        assertFalse(mochiRoomy(827.dp))
        // iPhone 17 Pro: 874pt less the 62/34pt safe area and the bar. The photo keeps the height instead.
        assertFalse(mochiRoomy(722.dp))
    }
}

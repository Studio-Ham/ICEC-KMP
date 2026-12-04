package com.studioham.icec.feature.editor

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Figma 727:719 (390dp, centered) and 727:760 (320dp, scrolls) for the build 10 tool [ToolRow], with the 64dp icon circles. */
class PhotoPreviewLayoutTest {
    private val row = ToolWidth * TOOL_COUNT + ToolGap * (TOOL_COUNT - 1)

    @Test
    fun regularWindowCentersAllToolsWith31dpSides() {
        assertEquals(328.dp, row)
        assertEquals(31.dp, (390.dp - row) / 2)
    }

    @Test
    fun narrowWindowScrollsAndShows64dpOfTheThirdTool() {
        val inset = 16.dp
        val third = 320.dp - inset * 2 - (ToolWidth + ToolGap) * 2
        assertEquals(64.dp, third)
    }

    /** Figma 727:734 / 727:775: a 104 x 100dp item (20dp label line) in a 124dp bar. */
    @Test
    fun theToolBarIs124dpWithA100dpItem() {
        val item = ToolItemVertical + ToolCircle + 8.dp + 20.dp + ToolItemVertical
        assertEquals(100.dp, item)
        assertEquals(124.dp, ToolRowTop + item + ToolRowBottom)
    }

    /** User decision 2026-12-02: a 64dp icon circle fits each 104dp item inside its 4dp side padding. */
    @Test
    fun theIconCircleFitsInsideEachTool() {
        assertEquals(64.dp, ToolCircle)
        assertTrue(ToolCircle <= ToolWidth - 4.dp * 2)
    }
}

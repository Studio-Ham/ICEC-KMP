package com.studioham.icec.feature.editor.mochi.recording

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals

/** User decision 2026-12-02: the clip shows the 1x photo rect of the screen with the current zoom and pan. */
class MochiRecordedFrameTest {
    private val photo = IntSize(800, 600)

    // A 400 x 300 fit rect, centered in a 400 x 500 viewport.
    private val fit = Rect(0f, 100f, 400f, 400f)

    @Test
    fun oneXFillsTheWholeFrame() {
        assertEquals(Rect(0f, 0f, 800f, 600f), recordedPhotoRect(fit, fit, photo))
    }

    @Test
    fun twoXCenteredShowsTheCenterHalf() {
        val shown = Rect(-200f, -50f, 600f, 550f)
        val target = recordedPhotoRect(shown, fit, photo)
        assertEquals(Rect(-400f, -300f, 1200f, 900f), target)
        // The frame (0..800, 0..600) maps back to the photo's center half: x 200..600, y 150..450.
        assertEquals(200f, -target.left * photo.width / target.width)
        assertEquals(150f, -target.top * photo.height / target.height)
    }

    @Test
    fun panShiftsTheFrame() {
        val shown = Rect(-200f, -50f, 600f, 550f).translate(100f, -40f)
        assertEquals(Rect(-200f, -380f, 1400f, 820f), recordedPhotoRect(shown, fit, photo))
    }

    @Test
    fun anEmptyFitKeepsTheWholeFrame() {
        assertEquals(Rect(0f, 0f, 800f, 600f), recordedPhotoRect(Rect.Zero, Rect.Zero, photo))
    }
}

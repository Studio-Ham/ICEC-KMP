package com.studioham.icec.feature.editor.mochi.recording

import kotlin.test.Test
import kotlin.test.assertEquals

class MochiRecordingUiTest {
    @Test
    fun recordingTimeKeepsMinutesAndPadsSeconds() {
        assertEquals("00:00", mochiRecordingTime(0))
        assertEquals("01:09", mochiRecordingTime(69))
        assertEquals("61:00", mochiRecordingTime(3_660))
    }
}

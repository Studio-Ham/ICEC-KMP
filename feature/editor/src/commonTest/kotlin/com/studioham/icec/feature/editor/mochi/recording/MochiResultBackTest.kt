package com.studioham.icec.feature.editor.mochi.recording

import kotlin.test.Test
import kotlin.test.assertEquals

/** UX-059: Android back on the Mochi recording result. */
class MochiResultBackTest {
    @Test
    fun backClosesTheQuestionFirst() {
        assertEquals(ResultBack.CloseQuestion, resultBack(asking = true, save = MochiClipSave.Ready))
        assertEquals(ResultBack.CloseQuestion, resultBack(asking = true, save = MochiClipSave.Saved))
    }

    @Test
    fun aSavedClipClosesWithoutAsking() {
        assertEquals(ResultBack.Close, resultBack(asking = false, save = MochiClipSave.Saved))
    }

    @Test
    fun aClipThatSavesWaits() {
        assertEquals(ResultBack.Wait, resultBack(asking = false, save = MochiClipSave.Saving))
    }

    @Test
    fun anUnsavedClipAsksBeforeItIsDeleted() {
        assertEquals(ResultBack.Ask, resultBack(asking = false, save = MochiClipSave.Ready))
        assertEquals(ResultBack.Ask, resultBack(asking = false, save = null))
    }
}

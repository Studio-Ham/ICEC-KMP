package com.studioham.icec.feature.editor.mochi.recording

import com.studioham.icec.media.MochiClipExporter
import com.studioham.icec.media.SaveException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MochiClipActionsTest {
    private class FakeExporter : MochiClipExporter {
        var saveResult = CompletableDeferred<Unit>()
        var shareResult = CompletableDeferred<Unit>()
        val saved = mutableListOf<String>()
        val shared = mutableListOf<String>()

        override suspend fun save(path: String) {
            saved += path
            saveResult.await()
        }

        override suspend fun share(path: String) {
            shared += path
            shareResult.await()
        }
    }

    @Test
    fun saveIsOffWhileSavingAndStaysSavedForTheClip() =
        runTest(UnconfinedTestDispatcher()) {
            val exporter = FakeExporter()
            val actions = MochiClipActions("clip.mp4", exporter, this)
            actions.save()
            assertEquals(MochiClipSave.Saving, actions.save)
            actions.save()
            exporter.saveResult.complete(Unit)
            assertEquals(MochiClipSave.Saved, actions.save)
            actions.save()
            assertEquals(listOf("clip.mp4"), exporter.saved)
            assertNull(actions.notice)
        }

    @Test
    fun saveFailuresMapToTheSaveTextsAndAllowARetry() =
        runTest(UnconfinedTestDispatcher()) {
            val exporter = FakeExporter()
            val actions = MochiClipActions("clip.mp4", exporter, this)
            val expected =
                listOf(
                    SaveException.NoSpace() to MochiClipIssue.NoSpace,
                    SaveException.NoPermission() to MochiClipIssue.NoPermission,
                    UnsupportedOperationException("pending") to MochiClipIssue.SaveFailed,
                )
            for ((error, issue) in expected) {
                exporter.saveResult = CompletableDeferred()
                actions.save()
                exporter.saveResult.completeExceptionally(error)
                assertEquals(MochiClipSave.Ready, actions.save)
                assertEquals(issue, actions.notice?.issue)
            }
            assertEquals(3, exporter.saved.size)
        }

    @Test
    fun shareIsOffUntilTheSheetOpensAndAFailureShowsANotice() =
        runTest(UnconfinedTestDispatcher()) {
            val exporter = FakeExporter()
            val actions = MochiClipActions("clip.mp4", exporter, this)
            actions.share()
            assertTrue(actions.sharing)
            actions.share()
            exporter.shareResult.complete(Unit)
            assertFalse(actions.sharing)
            assertEquals(listOf("clip.mp4"), exporter.shared)

            exporter.shareResult = CompletableDeferred()
            actions.share()
            exporter.shareResult.completeExceptionally(IllegalStateException("no window"))
            assertFalse(actions.sharing)
            assertEquals(MochiClipIssue.ShareFailed, actions.notice?.issue)
        }

    @Test
    fun dismissClearsOnlyTheShownNotice() =
        runTest(UnconfinedTestDispatcher()) {
            val exporter = FakeExporter()
            val actions = MochiClipActions("clip.mp4", exporter, this)
            actions.share()
            exporter.shareResult.completeExceptionally(IllegalStateException())
            val first = actions.notice!!
            exporter.shareResult = CompletableDeferred()
            actions.share()
            exporter.shareResult.completeExceptionally(IllegalStateException())
            val second = actions.notice!!
            actions.dismiss(first)
            assertSame(second, actions.notice)
            actions.dismiss(second)
            assertNull(actions.notice)
        }
}

package com.studioham.icec.media

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MochiClipPlaybackTest {
    @Test
    fun closeReleasesThePlayerBeforeDeletingTheClip() =
        runBlocking {
            val releaseCount = MutableStateFlow(0)
            val releaseCountAtDeletion = CompletableDeferred<Int>()
            val playback = playback { releaseCountAtDeletion.complete(releaseCount.value) }
            val release: () -> Unit = { releaseCount.value++ }
            assertTrue(playback.attach(release))

            playback.close()
            playback.detach(release)
            playback.close()

            assertEquals(1, releaseCount.value)
            assertEquals(1, withTimeout(5_000) { releaseCountAtDeletion.await() })
        }

    @Test
    fun closeRejectsAndReleasesAnyLateAttachment() =
        runBlocking {
            val deleted = CompletableDeferred<Unit>()
            val playback = playback { deleted.complete(Unit) }
            playback.close()
            var released = false
            assertFalse(playback.attach { released = true })
            assertTrue(released)
            withTimeout(5_000) { deleted.await() }
        }

    @Test
    fun previewStartsPausedAndReplayStartsAtZero() {
        val playback = playback {}
        playback.toggle()
        assertFalse(playback.state.isPlaying)
        playback.prepared(12_000)
        assertFalse(playback.state.isPlaying)
        assertEquals(0L, playback.state.positionMillis)
        playback.toggle()
        assertTrue(playback.state.isPlaying)
        playback.positionChanged(5_000)
        playback.toggle()
        assertFalse(playback.state.isPlaying)
        assertEquals(5_000L, playback.state.positionMillis)
        playback.ended()
        assertEquals(12_000L, playback.state.positionMillis)
        playback.toggle()
        assertTrue(playback.state.isPlaying)
        assertEquals(0L, playback.state.positionMillis)
    }

    @Test
    fun pauseStopsPlaybackAndKeepsThePosition() {
        val playback = playback {}
        playback.pause()
        assertFalse(playback.state.isPlaying)
        playback.prepared(12_000)
        playback.toggle()
        playback.positionChanged(4_000)
        playback.pause()
        assertFalse(playback.state.isPlaying)
        assertEquals(MochiPlaybackStatus.Ready, playback.state.status)
        assertEquals(4_000L, playback.state.positionMillis)
        assertEquals("app-temp/mochi.mp4", playback.path)
    }

    private fun playback(onDelete: () -> Unit): MochiClipPlayback =
        MochiClipPlayback(
            MochiRecordingClip(
                object : RecordingFile {
                    override val path = "app-temp/mochi.mp4"

                    override fun checkSpace() = Unit

                    override fun delete() = onDelete()
                },
                Dispatchers.Default,
            ),
        )
}

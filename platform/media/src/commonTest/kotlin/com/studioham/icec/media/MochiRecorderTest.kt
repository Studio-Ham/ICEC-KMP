package com.studioham.icec.media

import androidx.compose.ui.graphics.layer.GraphicsLayer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MochiRecorderTest {
    @Test
    fun boundedIntakeKeepsSlotTimingAndFinalizesOneClip() =
        runBlocking {
            withTimeout(5_000) {
                val recorder = FakeBackend(holdAppend = true)
                val session = recorder.start()
                val base = 1_000_000_000L
                val interval = MochiRecordingSession.FRAME_INTERVAL_NANOS
                assertTrue(session.append(base))
                assertEquals(0L, recorder.timestamps.receive())
                assertFalse(session.append(base))
                assertFalse(session.append(base + interval / 2 - 1))
                assertTrue(session.append(base + 2 * interval))
                // The encoder holds slot 0 and the channel holds slot 2, so slot 3 is dropped and released.
                assertFalse(session.append(base + 3 * interval))
                val stopping = async(start = CoroutineStart.UNDISPATCHED) { session.stop() }
                val duplicateStop = async(start = CoroutineStart.UNDISPATCHED) { session.stop() }
                assertEquals(MochiRecordingStatus.Finalizing, session.status.value)
                recorder.appendAllowed.complete(Unit)
                assertEquals(2 * 1_000_000L / 60, recorder.timestamps.receive())
                val clip = assertNotNull(stopping.await())
                assertSame(clip, duplicateStop.await())
                assertEquals(3 * 1_000_000L / 60, recorder.end.await())
                assertTrue(recorder.closed.isCompleted)
                assertFalse(recorder.deleted.isCompleted)
                assertEquals(3, recorder.rendered)
                assertEquals(3, recorder.released)
                assertEquals(MochiRecordingStatus.Completed, session.status.value)
                clip.delete()
                assertTrue(recorder.deleted.isCompleted)
                assertNull(session.stop())
            }
        }

    @Test
    fun timelineGivesOneFrameEachSixtiethOfASecondOnAnyDisplayRate() {
        fun slots(periodNanos: Long): List<Long> {
            val timeline = RecordingTimeline()
            return (0L..8L).mapNotNull { frame ->
                val timestamp = 5_000_000_000L + frame * periodNanos
                timeline.next(timestamp)?.also { timeline.accept(it, timestamp) }
            }
        }
        assertEquals((0L..8L).toList(), slots(16_666_667))
        assertEquals(listOf(0L, 1, 2, 3, 4, 5), slots(11_111_111))
        assertEquals(listOf(0L, 1, 2, 3, 4), slots(8_333_333))
        val timeline = RecordingTimeline()
        timeline.accept(0, 1_000)
        assertNull(timeline.next(999))
    }

    @Test
    fun outputKeepsTheSourceRatioWithAnEvenLongEdgeOfAtMost1920() {
        assertEquals(RecordingSize(1920, 1440), RecordingSize.fit(2048, 1536))
        assertEquals(RecordingSize(1440, 1920), RecordingSize.fit(1536, 2048))
        assertEquals(RecordingSize(1000, 750), RecordingSize.fit(1001, 751))
        assertEquals(11_849_142, RecordingSize(1920, 1440).bitrate)
    }

    @Test
    fun renderFailureFailsTheClipAndDeletesTheFile() =
        runBlocking {
            withTimeout(5_000) {
                val recorder = FakeBackend(renderError = true)
                val session = recorder.start()
                assertFalse(session.append(0))
                assertNull(session.stop())
                assertEquals(MochiRecordingStatus.Failed, session.status.value)
                assertTrue(recorder.closed.isCompleted)
                assertTrue(recorder.deleted.isCompleted)
            }
        }

    @Test
    fun cancellingWhilePreparingNeverOpensAFile() =
        runBlocking {
            withTimeout(5_000) {
                val backend = FakeBackend()
                val lock = Mutex(locked = true)
                val session = MochiRecordingSession(backend, RecordingSize.fit(320, 640), Dispatchers.Default, lock)
                session.start()
                session.cancel()
                lock.unlock()
                assertNull(session.stop())
                assertEquals(MochiRecordingStatus.Cancelled, session.status.value)
                assertFalse(backend.fileOpened.isCompleted)
            }
        }

    @Test
    fun cancellationWinsWhileEncoderFinalizes() =
        runBlocking {
            withTimeout(5_000) {
                val recorder = FakeBackend(holdFinish = true)
                val session = recorder.start()
                assertTrue(session.append(0))
                val stopping = async { session.stop() }
                recorder.end.await()
                session.cancel()
                session.cancel()
                recorder.finishAllowed.complete(Unit)
                assertNull(stopping.await())
                assertEquals(MochiRecordingStatus.Cancelled, session.status.value)
                assertTrue(recorder.closed.isCompleted)
                assertTrue(recorder.deleted.isCompleted)
            }
        }

    @Test
    fun cancellingACompletedUnclaimedClipDeletesIt() =
        runBlocking {
            withTimeout(5_000) {
                val recorder = FakeBackend()
                val session = recorder.start()
                assertTrue(session.append(0))
                assertNotNull(session.stop())
                session.cancel()
                recorder.deleted.await()
                assertNull(session.stop())
            }
        }

    @Test
    fun lowSpaceAndEncoderErrorsReleaseTheFileWithoutPreview() =
        runBlocking {
            withTimeout(5_000) {
                val errors =
                    listOf(
                        FakeBackend(spaceError = true) to MochiRecordingStatus.InsufficientStorage,
                        FakeBackend(encodeError = true) to MochiRecordingStatus.Failed,
                        FakeBackend(finishError = true) to MochiRecordingStatus.Failed,
                    )
                for ((recorder, status) in errors) {
                    val session = recorder.start()
                    assertTrue(session.append(0))
                    assertNull(session.stop())
                    assertEquals(status, session.status.value)
                    assertTrue(recorder.closed.isCompleted)
                    assertTrue(recorder.deleted.isCompleted)
                }
            }
        }

    @Test
    fun stoppingWithoutAnyFramesCannotProduceAPreview() =
        runBlocking {
            withTimeout(5_000) {
                val recorder = FakeBackend()
                val session = recorder.start()
                assertNull(session.stop())
                assertEquals(MochiRecordingStatus.Failed, session.status.value)
                assertFalse(recorder.end.isCompleted)
                assertTrue(recorder.deleted.isCompleted)
            }
        }

    private class FakeBackend(
        holdAppend: Boolean = false,
        holdFinish: Boolean = false,
        private val spaceError: Boolean = false,
        private val encodeError: Boolean = false,
        private val finishError: Boolean = false,
        private val renderError: Boolean = false,
    ) : RecordingBackend {
        var rendered = 0
        var released = 0
        val fileOpened = CompletableDeferred<Unit>()
        val deleted = CompletableDeferred<Unit>()
        val closed = CompletableDeferred<Unit>()
        val end = CompletableDeferred<Long>()
        val timestamps = Channel<Long>(Channel.UNLIMITED)
        val appendAllowed = CompletableDeferred<Unit>().apply { if (!holdAppend) complete(Unit) }
        val finishAllowed = CompletableDeferred<Unit>().apply { if (!holdFinish) complete(Unit) }

        suspend fun start(): MochiRecordingSession =
            MochiRecorder(this, Dispatchers.Default).start(390, 800).also { session ->
                session.status.first { it == MochiRecordingStatus.Recording }
            }

        override fun newFile(): RecordingFile {
            fileOpened.complete(Unit)
            return object : RecordingFile {
                override val path = "local-clip.mp4"

                override fun checkSpace() {
                    if (spaceError) throw RecordingStorageException()
                }

                override fun delete() {
                    deleted.complete(Unit)
                }
            }
        }

        override fun open(
            path: String,
            size: RecordingSize,
            cancelled: () -> Boolean,
        ): RecordingEncoder = FakeEncoder()

        inner class FakeEncoder : RecordingEncoder {
            fun next(): RecordingFrame = this@FakeBackend.next()

            override fun render(layer: GraphicsLayer): RecordingFrame = next()

            override suspend fun append(
                frame: RecordingFrame,
                timestampMicros: Long,
            ) {
                if (encodeError) error("Encoder failure")
                timestamps.send(timestampMicros)
                appendAllowed.await()
            }

            override suspend fun finish(endMicros: Long) {
                if (finishError) error("Finalization failure")
                end.complete(endMicros)
                finishAllowed.await()
            }

            override fun close() {
                closed.complete(Unit)
            }
        }

        fun next(): RecordingFrame {
            if (renderError) error("Render failure")
            rendered++
            return object : RecordingFrame {
                private var done = false

                override fun release() {
                    if (!done) released++
                    done = true
                }
            }
        }
    }

    /** Offers a fake frame through the session's real intake path. */
    private fun MochiRecordingSession.append(timestampNanos: Long): Boolean =
        offer(timestampNanos) { (this as FakeBackend.FakeEncoder).next() }
}

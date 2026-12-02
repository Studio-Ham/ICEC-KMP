package com.studioham.icec.media

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MochiRecorderAndroidTest {
    @Test
    fun ranksHardwareSixtyFpsExactMatchFirstAcrossAspectRatios() {
        val sizes =
            listOf(
                RecordingSize.fit(2048, 1536), // 1920 x 1440 landscape
                RecordingSize.fit(1536, 2048), // 1440 x 1920 portrait
                RecordingSize.fit(2048, 2048), // 1920 x 1920 square
                RecordingSize.fit(1001, 751), // 1000 x 750 even non-16-aligned
            )
        for (size in sizes) {
            val candidates =
                listOf(
                    candidate("c2.android.avc.encoder", hardware = false, exact = true, exactRate = true),
                    candidate("c2.qti.avc.encoder.slow", hardware = true, exact = true, exactRate = false),
                    candidate("c2.qti.avc.encoder", hardware = true, exact = true, exactRate = true),
                    candidate("OMX.google.h264.encoder", hardware = false, exact = true, exactRate = false),
                )
            val ranked = rankAvcEncoders(size, candidates)
            assertEquals(
                listOf(
                    "c2.qti.avc.encoder",
                    "c2.qti.avc.encoder.slow",
                    "c2.android.avc.encoder",
                    "OMX.google.h264.encoder",
                ),
                ranked.map { it.name },
                "Ranking mismatch for $size",
            )
            assertEquals(size.width, ranked.first().width)
            assertEquals(size.height, ranked.first().height)
            assertTrue(ranked.first().exactMatch)
        }
    }

    @Test
    fun fallsBackToLargestAspectPreservingAlignedSizeWhenMacroblockAreaIsCapped() {
        // Simulates a Level 4.1/4.2 codec whose axes reach 2048 but total pixels cap at 1920 * 1088.
        val maxPixels = 1920 * 1088
        val cappedHardware =
            AvcEncoderCandidate(
                name = "c2.hw.capped",
                hardwareAccelerated = true,
                widthAlignment = 16,
                heightAlignment = 16,
                minWidth = 64,
                maxWidth = 2048,
                minHeight = 64,
                maxHeight = 2048,
                supportsExactSize = false,
                supportsExactSizeAndRate = false,
                supportsSize = { w, h -> w % 16 == 0 && h % 16 == 0 && w * h <= maxPixels },
            )
        val requested = RecordingSize(1440, 1920) // 3:4 portrait (2.76M px > 2.09M px cap)
        val fitted = assertNotNull(fitAlignedSize(requested.width, requested.height, cappedHardware))
        val (w, h) = fitted
        assertEquals(0, w % 16)
        assertEquals(0, h % 16)
        assertTrue(w * h <= maxPixels)
        assertTrue(w >= 1200 && h >= 1600, "Expected near-cap portrait size, got ${w}x$h")
        val requestedAspect = requested.width.toDouble() / requested.height
        val fittedAspect = w.toDouble() / h
        assertTrue(abs(requestedAspect - fittedAspect) < 0.02, "Aspect drifted: $requestedAspect vs $fittedAspect")

        // When no codec supports exact size, ranking still prefers hardware with largest valid area.
        val ranked = rankAvcEncoders(requested, listOf(cappedHardware))
        assertEquals(1, ranked.size)
        assertFalse(ranked.single().exactMatch)
        assertEquals(w, ranked.single().width)
        assertEquals(h, ranked.single().height)
    }

    @Test
    fun classifiesLegacyHardwareAndSoftwareCodecNames() {
        assertTrue(isHardwareCodecName("OMX.qcom.video.encoder.avc"))
        assertTrue(isHardwareCodecName("c2.exynos.h264.encoder"))
        assertTrue(isHardwareCodecName("c2.mtk.avc.encoder"))
        assertFalse(isHardwareCodecName("OMX.google.h264.encoder"))
        assertFalse(isHardwareCodecName("c2.android.avc.encoder"))
        assertFalse(isHardwareCodecName("OMX.ffmpeg.h264.encoder"))
    }

    @Test
    fun recordingStatsComputesSixtyFpsAndCountsSlotGaps() {
        val stats = AndroidRecordingStats()
        // 61 consecutive 60fps slots: 0..60 -> 1.000s, 60.0 fps, 0 gaps
        for (slot in 0L..60L) {
            stats.rendered(1_200L + slot * 10L)
            stats.appended(slot * 1_000_000L / 60L, 2_500L + slot * 5L)
        }
        val steady = stats.summary(samples = 61)
        assertTrue(steady.contains("renders=61"), steady)
        assertTrue(steady.contains("appends=61"), steady)
        assertTrue(steady.contains("samples=61"), steady)
        assertTrue(steady.contains("durationS=1.0"), steady)
        assertTrue(steady.contains("encodedFps=60.0"), steady)
        assertTrue(steady.contains("slotGaps=0"), steady)

        // Skipping slot 61 and jumping straight to slot 63 records 1 gap.
        stats.appended(63L * 1_000_000L / 60L, 3_000L)
        assertTrue(stats.summary(samples = 62).contains("slotGaps=1"))
    }

    @Test
    fun backendCleansStaleClipsOnceLeavesOtherFilesAndDeletesCurrentClip() {
        val root = createTempDirectory("mochi-android-recorder-test").toFile()
        try {
            val dir = File(root, RECORDING_DIRECTORY_NAME).apply { mkdirs() }
            val stale = File(dir, "clip-stale.mp4").apply { writeText("old") }
            val unrelated = File(dir, "keep.txt").apply { writeText("keep") }

            val backend = AndroidRecordingBackend({ dir }, verifySpace = {})
            val first = backend.newFile()
            assertFalse(stale.exists(), "Stale clip should be cleaned on first session")
            assertTrue(unrelated.exists(), "Unrelated files must not be deleted")
            val firstFile = File(first.path)
            assertTrue(firstFile.exists())

            // Second clip in same process must not delete the still-active first clip.
            val second = backend.newFile()
            assertTrue(firstFile.exists())
            assertTrue(File(second.path).exists())

            first.delete()
            first.delete() // idempotent when already deleted
            assertFalse(firstFile.exists())

            second.delete()
            assertFalse(File(second.path).exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun backendThrowsRecordingStorageExceptionWhenSpaceCheckFails() {
        val root = createTempDirectory("mochi-android-storage-test").toFile()
        try {
            val dir = File(root, RECORDING_DIRECTORY_NAME)
            val backend = AndroidRecordingBackend({ dir }, verifySpace = { throw RecordingStorageException() })
            assertFailsWith<RecordingStorageException> { backend.newFile() }
        } finally {
            root.deleteRecursively()
        }
    }

    private fun candidate(
        name: String,
        hardware: Boolean,
        exact: Boolean,
        exactRate: Boolean,
    ): AvcEncoderCandidate =
        AvcEncoderCandidate(
            name = name,
            hardwareAccelerated = hardware,
            widthAlignment = 2,
            heightAlignment = 2,
            minWidth = 16,
            maxWidth = 4096,
            minHeight = 16,
            maxHeight = 4096,
            supportsExactSize = exact,
            supportsExactSizeAndRate = exactRate,
            supportsSize = { w, h -> w in 16..4096 && h in 16..4096 && w % 2 == 0 && h % 2 == 0 },
        )
}

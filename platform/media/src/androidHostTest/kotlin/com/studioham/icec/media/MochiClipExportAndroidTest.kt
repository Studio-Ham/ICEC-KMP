package com.studioham.icec.media

import android.content.Intent
import java.io.File
import java.io.IOException
import java.util.Calendar
import java.util.TimeZone
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MochiClipExportAndroidTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val sampleMillis =
        Calendar
            .getInstance(utc)
            .apply {
                clear()
                set(2026, Calendar.DECEMBER, 2, 18, 5, 9)
            }.timeInMillis

    @Test
    fun mochiClipFileNameUsesExpectedTimestampFormat() {
        assertEquals("ICEC-mochi-20261202-180509.mp4", mochiClipFileName(sampleMillis, utc))
    }

    @Test
    fun videoSaveEntryUsesMoviesIcecAndPendingOnApi29PlusAndOmitsThemOnApi24To28() {
        val api29 = videoSaveEntry(sdkInt = 29, epochMillis = sampleMillis, timeZone = utc)
        assertEquals("ICEC-mochi-20261202-180509.mp4", api29.displayName)
        assertEquals("video/mp4", api29.mimeType)
        assertEquals("Movies/ICEC", api29.relativePath)
        assertTrue(api29.usePending)

        val api28 = videoSaveEntry(sdkInt = 28, epochMillis = sampleMillis, timeZone = utc)
        assertEquals("ICEC-mochi-20261202-180509.mp4", api28.displayName)
        assertEquals("video/mp4", api28.mimeType)
        assertNull(api28.relativePath)
        assertFalse(api28.usePending)

        val api24 = videoSaveEntry(sdkInt = 24, epochMillis = sampleMillis, timeZone = utc)
        assertNull(api24.relativePath)
        assertFalse(api24.usePending)
    }

    @Test
    fun mapSaveExceptionMapsNoSpaceAndNoPermissionAndPassesOthersThrough() {
        val noSpace = IOException("write failed: ENOSPC (No space left on device)")
        val mappedNoSpace = assertIs<SaveException.NoSpace>(mapSaveException(noSpace))
        assertSame(noSpace, mappedNoSpace.cause)

        val wrappedNoSpace = IllegalStateException("wrapper", IOException("ENOSPC"))
        val mappedWrapped = assertIs<SaveException.NoSpace>(mapSaveException(wrappedNoSpace))
        assertSame(wrappedNoSpace, mappedWrapped.cause)

        val noPermission = SecurityException("Permission Denial: writing MediaStore")
        val mappedNoPermission = assertIs<SaveException.NoPermission>(mapSaveException(noPermission))
        assertSame(noPermission, mappedNoPermission.cause)

        val other = IOException("stream closed")
        assertSame(other, mapSaveException(other))
    }

    @Test
    fun prepareShareCopyIsolatesFromSourceDeletionAndRemovesOldCopiesOnNextShare() {
        val cacheDir = createTempDirectory("mochi-share-cache").toFile()
        try {
            val recordingsDir = File(cacheDir, RECORDING_DIRECTORY_NAME).apply { mkdirs() }
            val unrelated = File(recordingsDir, "active.mp4").apply { writeBytes(byteArrayOf(9, 9)) }

            val firstSource = File(recordingsDir, "clip-1.mp4").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
            val firstCopy = prepareShareCopy(firstSource.absolutePath, cacheDir, sampleMillis, utc)
            assertEquals(File(cacheDir, "$MOCHI_SHARE_DIRECTORY_NAME/ICEC-mochi-20261202-180509.mp4"), firstCopy)
            assertContentEquals(byteArrayOf(1, 2, 3, 4), firstCopy.readBytes())

            // Closing the result deletes the temporary recording; the share copy must remain readable.
            assertTrue(firstSource.delete())
            assertTrue(firstCopy.exists())
            assertContentEquals(byteArrayOf(1, 2, 3, 4), firstCopy.readBytes())

            // Next share removes old copies in mochi-share without touching other cache directories.
            val secondSource = File(recordingsDir, "clip-2.mp4").apply { writeBytes(byteArrayOf(5, 6, 7)) }
            val secondCopy = prepareShareCopy(secondSource.absolutePath, cacheDir, sampleMillis + 1_000L, utc)
            assertEquals("ICEC-mochi-20261202-180510.mp4", secondCopy.name)
            assertFalse(firstCopy.exists(), "Old share copy should be removed on the next share")
            assertContentEquals(byteArrayOf(5, 6, 7), secondCopy.readBytes())
            assertTrue(unrelated.exists(), "Other cache directories must stay untouched")
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun prepareSaveCopySurvivesSourceDeletionWithLinkOrCopyFallback() {
        val cacheDir = createTempDirectory("mochi-save-cache").toFile()
        try {
            val source =
                File(cacheDir, "$RECORDING_DIRECTORY_NAME/clip.mp4").apply {
                    parentFile.mkdirs()
                    writeBytes(byteArrayOf(1, 2, 3))
                }
            val linked =
                prepareSaveCopy(source.absolutePath, cacheDir) { from, to ->
                    java.nio.file.Files
                        .createLink(File(to).toPath(), File(from).toPath())
                }
            // A failing link (and a stub link that creates nothing) falls back to a full copy.
            val copied = prepareSaveCopy(source.absolutePath, cacheDir) { _, _ -> error("EXDEV") }
            val stubbed = prepareSaveCopy(source.absolutePath, cacheDir) { _, _ -> }
            assertEquals(3, setOf(linked, copied, stubbed).size, "Each save gets its own file")
            for (copy in listOf(linked, copied, stubbed)) assertEquals(File(cacheDir, MOCHI_SAVE_DIRECTORY_NAME), copy.parentFile)

            // Close deletes the temporary recording while the save still reads its copy.
            assertTrue(source.delete())
            for (copy in listOf(linked, copied, stubbed)) assertContentEquals(byteArrayOf(1, 2, 3), copy.readBytes())
            assertFailsWith<IllegalStateException> { prepareSaveCopy(source.absolutePath, cacheDir) { _, _ -> } }
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun prepareShareCopyFailsWhenSourceFileIsMissing() {
        val cacheDir = createTempDirectory("mochi-share-missing").toFile()
        try {
            val missing = File(cacheDir, "does-not-exist.mp4")
            assertFailsWith<IllegalStateException> {
                prepareShareCopy(missing.absolutePath, cacheDir, sampleMillis, utc)
            }
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun mochiShareIntentSpecMatchesRequiredActionTypeExtraAndFlags() {
        val fromActivity = mochiShareIntentSpec(fromActivity = true)
        assertEquals(Intent.ACTION_SEND, fromActivity.action)
        assertEquals("video/mp4", fromActivity.mimeType)
        assertEquals(Intent.EXTRA_STREAM, fromActivity.streamExtraKey)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, fromActivity.sendFlags)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, fromActivity.chooserFlags)
        assertEquals(0, fromActivity.chooserFlags and Intent.FLAG_ACTIVITY_NEW_TASK)

        val fromNonActivity = mochiShareIntentSpec(fromActivity = false)
        assertEquals(Intent.ACTION_SEND, fromNonActivity.action)
        assertEquals("video/mp4", fromNonActivity.mimeType)
        assertEquals(Intent.EXTRA_STREAM, fromNonActivity.streamExtraKey)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, fromNonActivity.sendFlags)
        assertEquals(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK,
            fromNonActivity.chooserFlags,
        )

        assertEquals("com.studioham.icec.fileprovider", mochiShareAuthority("com.studioham.icec"))
    }
}

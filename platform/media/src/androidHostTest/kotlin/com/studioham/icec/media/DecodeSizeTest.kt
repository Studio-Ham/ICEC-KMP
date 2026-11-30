package com.studioham.icec.media

import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PR #64 re-review 3.1: the preview's long side never passes its cap, and a Gallery tile never decodes a whole panorama. */
class DecodeSizeTest {
    private fun ceilDiv(
        side: Int,
        sample: Int,
    ) = (side + sample - 1) / sample

    @Test
    fun api24to27PreviewSamplesTheLongSideUnderTheCap() {
        // width x height -> expected sample for a 2048px preview
        val cases =
            mapOf(
                (4032 to 3024) to 2,
                (8000 to 6000) to 4,
                (16000 to 3000) to 8,
                (10000 to 2000) to 8,
                (4097 to 100) to 4,
                (1000 to 750) to 1,
            )
        for ((size, expected) in cases) {
            val (width, height) = size
            val sample = sampleSize(width, height, 2048, 2048)
            assertEquals(expected, sample, "$width x $height")
            assertTrue(ceilDiv(maxOf(width, height), sample) <= 2048, "$width x $height")
        }
    }

    @Test
    fun api24to27TileKeepsTheShortSideButCapsAPanorama() {
        assertEquals(4, sampleSize(4032, 3024, 390, 390 * 4)) // 1008 x 756: short side still at least 390
        assertEquals(8, sampleSize(10000, 700, 390, 390 * 4)) // 1250 x 88 instead of 10000 x 700 (26.7 MiB)
    }

    @Test
    fun api28AndLaterScaleTheLongSideToTheCapExactly() {
        assertTrue((4032 * targetScale(4032, 3024, 2048, 2048)).toInt() in 2047..2048)
        assertTrue((16000 * targetScale(16000, 3000, 2048, 2048)).toInt() in 2047..2048)
        assertEquals(1f, targetScale(1000, 750, 2048, 2048)) // never scales up
        assertEquals(1f, targetScale(4032, 3024, Int.MAX_VALUE, Int.MAX_VALUE)) // original()
        assertTrue((3024 * targetScale(4032, 3024, 390, 1560)).toInt() in 389..390) // tile: short side 390
        assertTrue((10000 * targetScale(10000, 700, 390, 1560)).toInt() in 1559..1560) // panorama tile: long side capped
    }

    @Test
    fun decodeKeepsTheOriginalForIntMaxAndCapsTheSaveSide() {
        assertEquals(1, sampleSize(4032, 3024, Int.MAX_VALUE, Int.MAX_VALUE)) // decode(id, Int.MAX_VALUE)
        assertEquals(2, sampleSize(8000, 6000, 4096, 4096)) // 4000 x 3000
        assertTrue((8000 * targetScale(8000, 6000, 4096, 4096)).toInt() in 4095..4096)
    }

    @Test
    fun dimensionsSwapTheSidesForTheFourQuarterTurnOrientations() {
        // EXIF 1-4 keep the stored sides; 5 (transpose), 6 (90), 7 (transverse) and 8 (270) swap them. 0 is undefined.
        for (orientation in 0..4) assertEquals(IntSize(4032, 3024), uprightSize(4032, 3024, orientation), "EXIF $orientation")
        for (orientation in 5..8) assertEquals(IntSize(3024, 4032), uprightSize(4032, 3024, orientation), "EXIF $orientation")
        assertNull(uprightSize(-1, -1, 1)) // BitmapFactory could not read the header
        assertNull(uprightSize(0, 3024, 6))
    }

    @Test
    fun saveCapIsHighOnlyFromApi29WithFourGibAndNoLowRamFlag() {
        val gib = 1024L * 1024 * 1024
        assertEquals(SaveResolutionCap(16_777_216L, 4096), deviceSaveCap(29, lowRam = false, totalMem = 4 * gib))
        assertEquals(SaveResolutionCap(12_600_000L, 4096), deviceSaveCap(28, lowRam = false, totalMem = 8 * gib))
        assertEquals(SaveResolutionCap(12_600_000L, 4096), deviceSaveCap(34, lowRam = true, totalMem = 8 * gib))
        assertEquals(SaveResolutionCap(12_600_000L, 4096), deviceSaveCap(34, lowRam = false, totalMem = 4 * gib - 1))
    }
}

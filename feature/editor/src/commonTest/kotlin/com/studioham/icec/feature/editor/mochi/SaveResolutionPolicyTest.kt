package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.unit.IntSize
import com.studioham.icec.feature.editor.mochi.SaveResolutionPolicy.Resolution
import com.studioham.icec.media.SaveResolutionCap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SaveResolutionPolicyTest {
    private val lowMemory = SaveResolutionCap() // 12.6MP, long side 4096
    private val general = SaveResolutionCap(maxPixels = 16_777_216L, maxLongSidePx = 4096)
    private val keep = Resolution(Int.MAX_VALUE, willDownscale = false)

    private fun resolve(
        width: Int,
        height: Int,
        cap: SaveResolutionCap,
    ) = SaveResolutionPolicy.resolve(IntSize(width, height), cap)

    @Test
    fun twelveMegapixelPhotosKeepTheirSizeOnEveryDevice() {
        // 4:3 cameras, iPhone 4032 x 3024 and Pixel 4080 x 3072 (D8), in both orientations.
        for (cap in listOf(lowMemory, general)) {
            for ((w, h) in listOf(4000 to 3000, 4032 to 3024, 4080 to 3072, 3024 to 4032)) {
                assertEquals(keep, resolve(w, h, cap), "$w x $h, $cap")
            }
        }
    }

    @Test
    fun largerPhotosDownscaleToTheLongSideCap() {
        for (cap in listOf(lowMemory, general)) {
            assertEquals(Resolution(4096, true), resolve(6000, 4000, cap), "24MP, $cap")
            assertEquals(Resolution(4096, true), resolve(8000, 6000, cap), "48MP, $cap")
            assertEquals(Resolution(4096, true), resolve(6000, 8000, cap), "48MP portrait, $cap")
        }
        // 4096 x 3072 still fits the low-memory pixel budget.
        assertTrue(4096L * 3072 <= lowMemory.maxPixels)
    }

    @Test
    fun panoramasDownscaleToTheLongSideCap() {
        for (cap in listOf(lowMemory, general)) {
            assertEquals(Resolution(4096, true), resolve(10000, 2000, cap), "20MP pano, $cap")
            // Under the pixel budget, but the long side is over 4096.
            assertEquals(Resolution(4096, true), resolve(8000, 1000, cap), "8MP pano, $cap")
        }
    }

    @Test
    fun anUnknownSizeCapsTheDecodeWithoutTheNotice() {
        for (cap in listOf(lowMemory, general)) {
            assertEquals(Resolution(4096, willDownscale = false), SaveResolutionPolicy.resolve(null, cap))
        }
    }

    @Test
    fun lowMemoryDevicesDownscaleWhatGeneralDevicesKeep() {
        // 16MP square and the exact 16,777,216px general cap: inside the general cap, over the low-memory one.
        for ((w, h) in listOf(4000 to 4000, 4096 to 4096)) {
            assertEquals(keep, resolve(w, h, general), "$w x $h")
            // A square's side becomes floor(sqrt(12,600,000)).
            assertEquals(Resolution(3549, true), resolve(w, h, lowMemory), "$w x $h")
        }
        assertTrue(3549L * 3549 <= lowMemory.maxPixels)
    }
}

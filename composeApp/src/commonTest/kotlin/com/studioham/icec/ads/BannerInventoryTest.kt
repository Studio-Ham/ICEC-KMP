package com.studioham.icec.ads

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BannerInventoryTest {
    private val home = BannerKey(BannerPlacement.Home, 360)
    private val result = BannerKey(BannerPlacement.PhotoResult, 360)
    private val source = FakeBannerLoader()
    private val inventory = BannerInventory(source::load)

    @Test
    fun requestsRequireConsentAndDoNotDuplicatePendingOrLoadedAds() {
        inventory.request(home)
        assertTrue(source.requests.isEmpty())

        inventory.allowRequests(true)
        inventory.request(home)
        inventory.request(home)
        inventory.request(result)
        val loaded = LoadedBanner("home", 50)
        source.requests.first().finish(loaded)
        inventory.request(home)

        assertEquals(listOf(home, result), source.requests.map { it.key })
        assertEquals(loaded, inventory.available(home))
        assertNull(inventory.available(result))
    }

    @Test
    fun withdrawalDisposesEveryEntryAndIgnoresStaleCallbacks() {
        inventory.allowRequests(true)
        inventory.request(home)
        inventory.request(result)
        source.requests.first().finish(LoadedBanner("home", 50))

        inventory.allowRequests(false)
        assertTrue(source.requests.all { it.disposed })
        assertNull(inventory.available(home))
        inventory.allowRequests(true)
        inventory.request(result)
        source.requests[1].finish(LoadedBanner("old consent", 50))
        assertNull(inventory.available(result))
    }

    @Test
    fun failureLeavesNoSlotAndNextRequestCanRetry() {
        inventory.allowRequests(true)
        inventory.request(result)
        source.requests.single().finish(null)
        assertTrue(source.requests.single().disposed)
        source.requests.single().finish(LoadedBanner("late callback", 50))
        assertNull(inventory.available(result))

        inventory.request(result)
        assertTrue(source.requests.first().disposed)
        val ad = LoadedBanner("next visit", 50)
        source.requests.last().finish(ad)
        assertEquals(ad, inventory.available(result))
    }

    @Test
    fun synchronousFailureDisposesTheRequestOnce() {
        var disposals = 0
        val synchronous =
            BannerInventory<String> { _, complete ->
                complete(null)
                val dispose: () -> Unit = { disposals++ }
                dispose
            }
        synchronous.allowRequests(true)
        synchronous.request(result)

        assertEquals(1, disposals)
        synchronous.allowRequests(false)
        assertEquals(1, disposals)
    }

    @Test
    fun mochiPreviewReusesTheRequestPreparedAtTheEditorWidth() {
        val homePrefetch = BannerKey(BannerPlacement.MochiResult, 360)
        val previewWidth = BannerKey(BannerPlacement.MochiResult, 352)
        inventory.allowRequests(true)
        inventory.request(homePrefetch)

        inventory.request(previewWidth)
        assertTrue(source.requests.first().disposed)
        source.requests.first().finish(LoadedBanner("old width", 50))
        assertNull(inventory.available(previewWidth))

        inventory.request(previewWidth)
        val ad = LoadedBanner("recording result", 50)
        source.requests.last().finish(ad)

        assertEquals(listOf(homePrefetch, previewWidth), source.requests.map { it.key })
        assertEquals(ad, inventory.available(previewWidth))
    }

    @Test
    fun layoutRequiresRoomForTheExistingControls() {
        assertTrue(bannerFits(390.dp, 800.dp, 1f))
        assertFalse(bannerFits(390.dp, 639.dp, 1f))
        assertFalse(bannerFits(390.dp, 750.dp, 2f))
        assertFalse(bannerFits(680.dp, 500.dp, 1f))
        assertFalse(bannerFits(600.dp, 800.dp, 1f))
    }

    private class FakeBannerLoader {
        val requests = mutableListOf<Request>()

        fun load(
            key: BannerKey,
            finish: (LoadedBanner<String>?) -> Unit,
        ): () -> Unit {
            val request = Request(key, finish)
            requests += request
            return { request.disposed = true }
        }

        class Request(
            val key: BannerKey,
            val finish: (LoadedBanner<String>?) -> Unit,
            var disposed: Boolean = false,
        )
    }
}

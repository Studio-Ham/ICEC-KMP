package com.studioham.icec.ads

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.studioham.icec.designsystem.isTwoPane
import com.studioham.icec.designsystem.separatingHinges
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

enum class BannerPlacement {
    Home,
    PhotoResult,
    MochiResult,
}

interface BannerAds {
    val privacyOptionsRequired: Boolean

    fun onHomeEntered() = Unit

    fun showPrivacyOptions()

    @Composable
    fun Banner(
        placement: BannerPlacement,
        width: Int,
        modifier: Modifier = Modifier,
        visible: Boolean = true,
    )
}

@Composable
internal fun BannerSlot(
    ads: BannerAds?,
    placement: BannerPlacement,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
) {
    if (ads == null || separatingHinges().isNotEmpty()) return
    val window = LocalWindowInfo.current.containerSize
    val eligible =
        with(LocalDensity.current) {
            bannerFits(window.width.toDp(), window.height.toDp(), fontScale)
        }
    if (!eligible) return

    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (maxWidth >= 320.dp) ads.Banner(placement, maxWidth.value.toInt(), visible = visible)
    }
}

internal fun bannerFits(
    width: Dp,
    height: Dp,
    fontScale: Float,
): Boolean = width < height && !isTwoPane(width, height) && height >= (640 + 160 * (fontScale - 1).coerceAtLeast(0f)).dp

data class BannerKey(
    val placement: BannerPlacement,
    val width: Int,
)

data class LoadedBanner<View>(
    val view: View,
    val height: Int,
)

/** One entry per placement. SDK callbacks and consumers are confined to the main thread. */
class BannerInventory<View>(
    private val load: (BannerKey, (LoadedBanner<View>?) -> Unit) -> (() -> Unit),
) {
    private val entries = mutableStateMapOf<BannerPlacement, Entry<View>>()
    private var revision by mutableIntStateOf(0)
    private var allowed by mutableStateOf(false)
    private var nextRequestId = 0L

    fun allowRequests(value: Boolean) {
        if (allowed == value) return
        allowed = value
        if (!value) {
            revision++
            val obsolete = entries.values.toList()
            entries.clear()
            obsolete.forEach { it.release() }
        }
    }

    @Composable
    fun displayedBanner(
        placement: BannerPlacement,
        width: Int,
        visible: Boolean,
    ): LoadedBanner<View>? {
        val key = BannerKey(placement, width)
        LaunchedEffect(key, allowed, revision) {
            if (allowed) {
                request(key)
                if (placement == BannerPlacement.Home) {
                    request(BannerKey(BannerPlacement.PhotoResult, width))
                    request(BannerKey(BannerPlacement.MochiResult, width))
                }
            }
        }
        if (!visible) return null
        val entry = currentEntry(key)
        val banner = entry?.banner
        if (placement != BannerPlacement.PhotoResult) return banner
        // Retain the initial selection's identity without retaining its native view.
        val initialRequest = remember(key, revision) { entry?.id?.takeIf { banner != null } }
        return banner?.takeIf { entry?.id == initialRequest }
    }

    internal fun available(key: BannerKey): LoadedBanner<View>? = currentEntry(key)?.banner

    private fun currentEntry(key: BannerKey): Entry<View>? = entries[key.placement]?.takeIf { it.key == key && !it.expired }

    internal fun request(key: BannerKey) {
        if (!allowed) return
        val existing = entries[key.placement]
        if (existing?.key == key && !existing.failed && !existing.expired) return
        val entry = Entry<View>(key, nextRequestId++)
        entries[key.placement] = entry
        existing?.release()
        val dispose =
            load(key) { banner ->
                if (entries[key.placement] === entry && !entry.completed) {
                    entry.banner = banner
                    entry.completed = true
                    if (entry.failed) entry.release()
                }
            }
        if (entries[key.placement] === entry && !entry.failed) {
            entry.dispose = dispose
        } else {
            dispose()
        }
    }

    private class Entry<View>(
        val key: BannerKey,
        val id: Long,
    ) {
        private val created = TimeSource.Monotonic.markNow()
        val expired get() = created.elapsedNow() >= 55.minutes
        var banner by mutableStateOf<LoadedBanner<View>?>(null)
        var completed = false
        val failed get() = completed && banner == null
        var dispose: (() -> Unit)? = null

        fun release() {
            val cancel = dispose
            dispose = null
            cancel?.invoke()
        }
    }
}

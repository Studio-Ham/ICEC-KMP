package com.studioham.icec.ads

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import platform.UIKit.UIView
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference

interface IosBannerBridge {
    fun start(observer: IosAdConsentObserver)

    fun showPrivacyOptions()

    fun loadBanner(
        placement: BannerPlacement,
        width: Int,
        receiver: IosBannerReceiver,
    ): IosBannerRequest?
}

interface IosAdConsentObserver {
    fun updateConsent(
        allowed: Boolean,
        privacyOptionsRequired: Boolean,
    )
}

interface IosBannerReceiver {
    fun loaded(
        view: UIView,
        height: Int,
    )

    fun failed()
}

interface IosBannerRequest {
    fun cancel()
}

@OptIn(ExperimentalNativeApi::class)
internal class IosBannerAds(
    private val bridge: IosBannerBridge,
) : BannerAds {
    private val inventory =
        BannerInventory<UIView> { key, complete ->
            val request =
                bridge.loadBanner(
                    key.placement,
                    key.width,
                    object : IosBannerReceiver {
                        override fun loaded(
                            view: UIView,
                            height: Int,
                        ) = complete(LoadedBanner(view, height))

                        override fun failed() = complete(null)
                    },
                )
            request?.let { it::cancel } ?: {}
        }

    override var privacyOptionsRequired by mutableStateOf(false)
        private set

    override fun onHomeEntered() {
        val ads = WeakReference(this)
        bridge.start(
            object : IosAdConsentObserver {
                override fun updateConsent(
                    allowed: Boolean,
                    privacyOptionsRequired: Boolean,
                ) {
                    ads.get()?.updateConsent(allowed, privacyOptionsRequired)
                }
            },
        )
    }

    private fun updateConsent(
        allowed: Boolean,
        privacyOptionsRequired: Boolean,
    ) {
        this.privacyOptionsRequired = privacyOptionsRequired
        inventory.allowRequests(allowed)
    }

    override fun showPrivacyOptions() = bridge.showPrivacyOptions()

    @Composable
    override fun Banner(
        placement: BannerPlacement,
        width: Int,
        modifier: Modifier,
        visible: Boolean,
    ) {
        val banner = inventory.displayedBanner(placement, width, visible) ?: return
        key(banner.view) {
            UIKitView(
                factory = { banner.view },
                modifier = modifier.width(width.dp).height(banner.height.dp),
                properties =
                    UIKitInteropProperties(
                        interactionMode = UIKitInteropInteractionMode.NonCooperative,
                        isNativeAccessibilityEnabled = true,
                    ),
            )
        }
    }
}

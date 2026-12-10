package com.studioham.icec.ads

import android.util.Log
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.banner.AdSize
import com.google.android.libraries.ads.mobile.sdk.banner.AdView
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAd
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAdRequest
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import com.google.android.ump.ConsentInformation.PrivacyOptionsRequirementStatus
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.studioham.icec.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal class AndroidBannerAds(
    private val activity: ComponentActivity,
) : BannerAds,
    DefaultLifecycleObserver {
    private val consent = UserMessagingPlatform.getConsentInformation(activity)
    private val inventory = BannerInventory(::load)
    private var starting = false
    private var initialized = false
    private var consentPendingPresentation = false
    private var onStartupConsentFinished: (() -> Unit)? = null
    private var presenting = false
    private var closed = false
    override var privacyOptionsRequired by mutableStateOf(false)
        private set

    fun start(onConsentFinished: () -> Unit) {
        onStartupConsentFinished = onConsentFinished
        activity.lifecycle.addObserver(this)
        consent.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                if (!closed) {
                    consentPendingPresentation = true
                    presentRequiredConsentIfResumed()
                }
            },
            { error ->
                Log.i(TAG, "Consent update: ${error.errorCode}")
                finishStartupConsent()
            },
        )
    }

    override fun onResume(owner: LifecycleOwner) = presentRequiredConsentIfResumed()

    private fun presentRequiredConsentIfResumed() {
        if (!consentPendingPresentation || closed || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        consentPendingPresentation = false
        UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
            error?.let { Log.i(TAG, "Consent form: ${it.errorCode}") }
            finishStartupConsent()
        }
    }

    private fun finishStartupConsent() {
        if (closed) return
        updateConsent()
        val onFinished = onStartupConsentFinished
        onStartupConsentFinished = null
        onFinished?.invoke()
    }

    override fun showPrivacyOptions() {
        if (!privacyOptionsRequired || presenting || closed) return
        presenting = true
        inventory.allowRequests(false)
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            error?.let { Log.i(TAG, "Privacy options: ${it.errorCode}") }
            presenting = false
            updateConsent()
        }
    }

    private fun updateConsent() {
        if (closed) return
        privacyOptionsRequired = consent.privacyOptionsRequirementStatus == PrivacyOptionsRequirementStatus.REQUIRED
        val allowed = !presenting && consent.canRequestAds()
        inventory.allowRequests(allowed && initialized)
        if (!allowed || starting || initialized) return
        starting = true
        val config = InitializationConfig.Builder(activity.getString(R.string.admob_app_id)).build()
        activity.lifecycleScope.launch(Dispatchers.IO) {
            MobileAds.initialize(activity.applicationContext, config) {
                activity.runOnUiThread {
                    initialized = true
                    updateConsent()
                }
            }
        }
    }

    @Composable
    override fun Banner(
        placement: BannerPlacement,
        width: Int,
        modifier: Modifier,
        visible: Boolean,
    ) {
        val ad = inventory.displayedBanner(placement, width, visible) ?: return
        key(ad.view) {
            AndroidView(
                factory = {
                    (ad.view.parent as? ViewGroup)?.removeView(ad.view)
                    ad.view
                },
                modifier = modifier.width(width.dp).height(ad.height.dp),
            )
        }
    }

    private fun load(
        key: BannerKey,
        completed: (LoadedBanner<AdView>?) -> Unit,
    ): () -> Unit {
        val size = AdSize.getLargePortraitAnchoredAdaptiveBannerAdSize(activity, key.width)
        val view = AdView(activity)
        var cancelled = false
        val unitResource =
            when (key.placement) {
                BannerPlacement.Home -> R.string.admob_banner_home
                BannerPlacement.PhotoResult -> R.string.admob_banner_photo_result
                BannerPlacement.MochiResult -> R.string.admob_banner_mochi_saved
            }
        view.loadAd(
            BannerAdRequest.Builder(activity.getString(unitResource), size).build(),
            object : AdLoadCallback<BannerAd> {
                override fun onAdLoaded(ad: BannerAd) {
                    activity.runOnUiThread {
                        if (!cancelled) {
                            completed(LoadedBanner(view, ad.getAdSize().height))
                        }
                    }
                }

                override fun onAdFailedToLoad(adError: LoadAdError) {
                    activity.runOnUiThread {
                        if (!cancelled) {
                            Log.i(TAG, "Banner ${key.placement}: ${adError.code}")
                            completed(null)
                        }
                    }
                }
            },
        )
        return {
            cancelled = true
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
        }
    }

    fun close() {
        closed = true
        onStartupConsentFinished = null
        activity.lifecycle.removeObserver(this)
        inventory.allowRequests(false)
    }

    private companion object {
        const val TAG = "IcecBannerAds"
    }
}

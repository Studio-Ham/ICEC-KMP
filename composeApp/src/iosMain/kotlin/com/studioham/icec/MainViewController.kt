package com.studioham.icec

import androidx.compose.ui.window.ComposeUIViewController
import com.studioham.icec.ads.IosBannerAds
import com.studioham.icec.ads.IosBannerBridge
import com.studioham.icec.designsystem.isLiquidGlassAvailable
import com.studioham.icec.face.IosFaceDetector
import com.studioham.icec.media.IosPhotoLibrary
import com.studioham.icec.media.IosPhotoPermission
import com.studioham.icec.navigation.NativeNavHost
import com.studioham.icec.navigation.Navigator
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIViewController

@Suppress("ktlint:standard:function-naming", "FunctionName")
fun MainViewController(bannerBridge: IosBannerBridge? = null): UIViewController {
    // SwiftUI can ask again (a rebuilt scene): keep the one host and its navigation state.
    host?.let { return it.controller }
    composeHost?.let { return it }
    val graph = createAppGraph(IosPhotoPermission(), IosPhotoLibrary(), IosFaceDetector())
    val ads = bannerBridge?.let(::IosBannerAds)
    // ADR-0009: iOS 26 uses native navigation. The `ICECComposeNavigation` default turns it off for a rollback.
    if (isLiquidGlassAvailable && !NSUserDefaults.standardUserDefaults.boolForKey("ICECComposeNavigation")) {
        val navigator = Navigator<Route>(Route.Home)
        return NativeNavHost(navigator, Route::backGesture) { RouteContent(it, navigator, graph, ads) }.also { host = it }.controller
    }
    return ComposeUIViewController { App(graph, ads = ads) }.also { composeHost = it }
}

/** The app's one native host; its controller's delegates are weak, so the host lives here. */
private var host: NativeNavHost<Route>? = null
private var composeHost: UIViewController? = null

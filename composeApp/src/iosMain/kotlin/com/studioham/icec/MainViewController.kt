package com.studioham.icec

import androidx.compose.ui.window.ComposeUIViewController
import com.studioham.icec.designsystem.isLiquidGlassAvailable
import com.studioham.icec.face.IosFaceDetector
import com.studioham.icec.media.IosPhotoLibrary
import com.studioham.icec.media.IosPhotoPermission
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIViewController

@Suppress("ktlint:standard:function-naming", "FunctionName")
fun MainViewController(): UIViewController {
    // SwiftUI can ask again (a rebuilt scene): keep the one shell and its navigation state.
    shell?.let { return it.controller }
    val graph = createAppGraph(IosPhotoPermission(), IosPhotoLibrary(), IosFaceDetector())
    // ADR-0009: iOS 26 uses native navigation. The `ICECComposeNavigation` default turns it off for a rollback.
    if (isLiquidGlassAvailable && !NSUserDefaults.standardUserDefaults.boolForKey("ICECComposeNavigation")) {
        return NativeNavigationShell(graph).also { shell = it }.controller
    }
    return ComposeUIViewController { App(graph) }
}

/** The app's one shell; its controller's delegates are weak, so the shell lives here. */
private var shell: NativeNavigationShell? = null

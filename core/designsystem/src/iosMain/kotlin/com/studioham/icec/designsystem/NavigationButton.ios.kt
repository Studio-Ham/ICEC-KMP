@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.studioham.icec.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.cValue
import platform.Foundation.NSOperatingSystemVersion
import platform.Foundation.NSProcessInfo

@Composable
actual fun NavigationButton(
    onClick: () -> Unit,
    contentDescription: String,
    icon: NavigationIcon,
    modifier: Modifier,
    useNativeGlass: Boolean,
    fallback: @Composable (Modifier) -> Unit,
) {
    if (!supportsNavigationGlass()) {
        fallback(modifier)
        return
    }
    if (!useNativeGlass || !LocalNativeGlassEnabled.current) {
        NavigationLookAlike(onClick, contentDescription, icon, modifier)
        return
    }
    val latestOnClick by rememberUpdatedState(onClick)
    Box(modifier.size(48.dp)) {
        UIKitView(
            factory = { NavigationGlassView() },
            modifier = Modifier.fillMaxSize(),
            update = { it.update(icon, contentDescription) { latestOnClick() } },
            onRelease = {
                it.onClick = null
                it.glass.effect = null
            },
            properties =
                UIKitInteropProperties(
                    interactionMode = UIKitInteropInteractionMode.NonCooperative,
                    isNativeAccessibilityEnabled = true,
                    placedAsOverlay = true,
                ),
        )
    }
}

internal fun supportsNavigationGlass(): Boolean =
    NSProcessInfo.processInfo.isOperatingSystemAtLeastVersion(
        cValue<NSOperatingSystemVersion> {
            majorVersion = 26
            minorVersion = 0
            patchVersion = 0
        },
    )

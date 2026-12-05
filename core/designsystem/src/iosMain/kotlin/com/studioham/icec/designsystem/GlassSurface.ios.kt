@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.cinterop.BetaInteropApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.studioham.icec.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.channels.Channel
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.Foundation.NSData
import platform.Foundation.create
import platform.UIKit.UIImage

actual val isLiquidGlassAvailable: Boolean
    get() = supportsNavigationGlass()

@Composable
actual fun GlassSurface(
    actions: List<GlassAction>,
    modifier: Modifier,
    useNativeGlass: Boolean,
    glassInset: DpSize,
    content: @Composable () -> Unit,
) {
    if (!isLiquidGlassAvailable) {
        Box(modifier) { content() }
        return
    }
    if (!useNativeGlass || !LocalNativeGlassEnabled.current) {
        Box(modifier) {
            Box(Modifier.matchParentSize().padding(glassInset.width, glassInset.height).glassLookAlike())
            content()
        }
        return
    }
    val layer = rememberGraphicsLayer()
    val scale = LocalDensity.current.density
    // Each redraw of content asks for a new snapshot; a conflated channel keeps only the latest request.
    val redraws = remember { Channel<Unit>(Channel.CONFLATED) }
    var view by remember { mutableStateOf<GlassSurfaceView?>(null) }
    val latest = remember { arrayOfNulls<UIImage>(1) }
    // Compose draws content itself until the first snapshot sits on the glass, so nothing blinks on mount.
    var captured by remember { mutableStateOf(false) }
    LaunchedEffect(layer, scale) {
        for (request in redraws) {
            val image = layer.toImageBitmap().toUIImage(scale) ?: continue
            latest[0] = image
            view?.setContent(image)
            captured = true
        }
    }
    SideEffect { view?.update(actions, glassInset.width.value.toDouble(), glassInset.height.value.toDouble()) }
    Box(modifier) {
        Box(
            (if (actions.isEmpty()) Modifier else Modifier.clearAndSetSemantics {})
                // An own layer: a parent redraw (a timer, an animation beside it) replays the layer and does not
                // snapshot again; only a change in content does.
                .graphicsLayer()
                .drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    if (!captured) drawLayer(layer)
                    redraws.trySend(Unit)
                },
        ) { content() }
        UIKitView(
            factory = {
                GlassSurfaceView().also {
                    it.update(actions, glassInset.width.value.toDouble(), glassInset.height.value.toDouble())
                    it.setContent(latest[0])
                    view = it
                }
            },
            modifier = Modifier.matchParentSize(),
            onRelease = {
                view = null
                it.setContent(null)
            },
            properties =
                UIKitInteropProperties(
                    interactionMode = if (actions.isEmpty()) null else UIKitInteropInteractionMode.NonCooperative,
                    isNativeAccessibilityEnabled = actions.isNotEmpty(),
                    placedAsOverlay = true,
                ),
        )
    }
}

private fun ImageBitmap.toUIImage(scale: Float): UIImage? {
    val bytes = Image.makeFromBitmap(asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes ?: return null
    if (bytes.isEmpty()) return null
    val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
    return UIImage.imageWithData(data, scale.toDouble())
}

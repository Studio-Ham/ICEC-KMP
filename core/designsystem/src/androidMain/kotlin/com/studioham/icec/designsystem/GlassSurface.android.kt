package com.studioham.icec.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize

actual val isLiquidGlassAvailable: Boolean = false

@Composable
actual fun GlassSurface(
    actions: List<GlassAction>,
    modifier: Modifier,
    useNativeGlass: Boolean,
    glassInset: DpSize,
    content: @Composable () -> Unit,
) {
    Box(modifier) { content() }
}

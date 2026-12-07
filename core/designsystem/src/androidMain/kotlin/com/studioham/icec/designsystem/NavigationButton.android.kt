package com.studioham.icec.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
actual fun NavigationButton(
    onClick: () -> Unit,
    contentDescription: String,
    icon: NavigationIcon,
    modifier: Modifier,
    useNativeGlass: Boolean,
    fallback: @Composable (Modifier) -> Unit,
) {
    fallback(modifier)
}

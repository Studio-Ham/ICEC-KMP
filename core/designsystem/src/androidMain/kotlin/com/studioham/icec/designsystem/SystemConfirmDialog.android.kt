package com.studioham.icec.designsystem

import androidx.compose.runtime.Composable

/** Android keeps the Compose dialog ([isLiquidGlassAvailable] is false), so this is never shown. */
@Composable
actual fun SystemConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    cancelLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) = Unit
